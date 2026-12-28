import java.io.File
import groovy.json.JsonOutput
import org.gradle.api.GradleException
import com.android.build.api.variant.BuildConfigField
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.DependencyResult
import org.gradle.api.artifacts.result.ResolvedArtifactResult
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.artifacts.result.ResolvedVariantResult
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
}

// This private record is never an Android source or a distribution artifact.
abstract class RecordBuildInfo : DefaultTask() {
    @get:Input abstract val fields: MapProperty<String, String>
    @get:OutputFile abstract val record: RegularFileProperty

    @TaskAction fun writeRecord() {
        val destination = record.get().asFile
        destination.parentFile.mkdirs()
        destination.writeText(JsonOutput.toJson(fields.get().toSortedMap()) + "\n")
    }
}

object RuntimeModules {
    fun coordinate(id: ComponentIdentifier): String {
        require(id is ModuleComponentIdentifier) { "Unmapped non-Maven runtime artifact" }
        val parts = listOf(id.group, id.module, id.version)
        require(parts.all { it.matches(Regex("[A-Za-z0-9_.+-]+")) }) { "Unsafe Maven coordinate" }
        return parts.joinToString(":")
    }

    // Project the selected graph onto files. KMP metadata nodes can lead to platform
    // artifacts. Constraints (including BOM constraints) never introduce a dependency.
    fun graph(root: ResolvedComponentResult, modules: Set<String>): Map<String, List<String>> {
        val edges = mutableMapOf<String, MutableSet<String>>()
        val visited = mutableSetOf<Pair<String, ResolvedVariantResult>>()
        fun visit(parent: String, dependencies: Collection<DependencyResult>) {
            val children = edges.getOrPut(parent) { sortedSetOf() }
            for (edge in dependencies) {
                if (edge.isConstraint) continue
                require(edge is ResolvedDependencyResult) { "Unresolved runtime dependency" }
                val target = edge.selected
                val key = coordinate(target.id)
                val next = if (key in modules) {
                    if (key != parent) children.add(key)
                    key
                } else parent
                val selected = edge.resolvedVariant
                if (visited.add(next to selected)) visit(next, target.getDependenciesForVariant(selected))
            }
        }
        visit("app", root.dependencies)
        check(modules.isNotEmpty() && edges.keys == modules + "app") { "Runtime graph/artifact mismatch" }
        return edges.toSortedMap().mapValues { it.value.toList() }
    }

    fun hashes(files: Iterable<ResolvedArtifactResult>): Map<String, String> {
        val format = ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE
        return files.groupBy { coordinate(it.id.componentIdentifier) }.mapValues { (key, observations) ->
            val first = observations.first()
            val digest = sha256(first.file)
            // A published variant and an ad hoc artifact selector can expose the same
            // file through unequal Gradle IDs. A GAV alone cannot represent classifiers.
            for (other in observations.drop(1)) {
                check(
                    other.id.componentIdentifier == first.id.componentIdentifier &&
                        other.type == first.type &&
                        other.variant.attributes.getAttribute(format) == first.variant.attributes.getAttribute(format) &&
                        other.id.displayName == first.id.displayName &&
                        other.file.name == first.file.name &&
                        (other.id == first.id || Files.isSameFile(other.file.toPath(), first.file.toPath())) &&
                        sha256(other.file) == digest
                ) { "Ambiguous runtime artifact coordinates: $key" }
            }
            digest
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

abstract class GenerateReleaseSbom : DefaultTask() {
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @get:OutputFile abstract val receipt: RegularFileProperty
    @get:Input abstract val metadata: MapProperty<String, String>
    @get:Input abstract val graph: MapProperty<String, List<String>>
    @get:Input abstract val hashes: MapProperty<String, String>
    @get:Input abstract val publicSuffixHash: Property<String>
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val materialVectors: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val projectVectors: ConfigurableFileCollection

    // Record the editable source XML, independently of AAPT2 binary encodings and paths.
    private fun vectorHashes(files: FileCollection) = files.files.sortedBy { it.name }.map { file ->
        mapOf("name" to "chagul:sourceXmlSha256:" + file.name, "value" to RuntimeModules.sha256(file))
    }

    @TaskAction fun generate() {
        val checksum = receipt.get().asFile
        checksum.parentFile.mkdirs()
        Files.deleteIfExists(checksum.toPath())
        val info = metadata.get()
        val versionName = info.getValue("versionName")
        val appRef = "pkg:generic/" + info.getValue("android:applicationId") +
            "@" + versionName.replace("+", "%2B")
        val refs = mutableMapOf("app" to appRef)
        val libraries = hashes.get().toSortedMap().map { (key, hash) ->
            val (group, name, version) = key.split(':')
            val ref = "pkg:maven/$group/$name@$version".replace("+", "%2B")
            refs[key] = ref
            linkedMapOf<String, Any>(
                "type" to "library", "group" to group, "name" to name, "version" to version,
                "bom-ref" to ref, "purl" to ref,
                "hashes" to listOf(mapOf("alg" to "SHA-256", "content" to hash))
            ).apply {
                // Attribution checked against META-INF/LICENSE.txt in exactly these three JARs.
                if (group == "com.atlassian.commonmark" && version == "0.13.0" &&
                    name in setOf("commonmark", "commonmark-ext-gfm-strikethrough", "commonmark-ext-gfm-tables")
                ) {
                    put("licenses", listOf(mapOf("license" to mapOf("id" to "BSD-2-Clause"))))
                    put("copyright", "Copyright (c) 2015-2016, Atlassian Pty Ltd")
                }
                if (group == "dev.rikka.shizuku" && version == "13.1.5" &&
                    name in setOf("api", "provider", "aidl", "shared")
                ) {
                    put("licenses", listOf(mapOf("license" to mapOf("id" to "MIT"))))
                    put("copyright", "Copyright (c) 2021 RikkaW")
                    put("externalReferences", listOf(mapOf("type" to "license",
                        "url" to "https://raw.githubusercontent.com/RikkaApps/Shizuku-API/01e08879d58a5cb11a333535c6ddce9f7b7c88ff/LICENSE")))
                }
            }
        }
        fun bundled(name: String, ref: String, source: String, license: String) =
            linkedMapOf<String, Any>(
                "type" to "data",
                "name" to name,
                "bom-ref" to ref,
                "externalReferences" to listOf(mapOf("type" to "website", "url" to source)),
                "licenses" to listOf(mapOf("license" to mapOf("id" to license)))
            )
        // An absent license claim plus review properties is intentional. Never turn an
        // unresolved upstream notice into an SPDX grant, or an optional download into data.
        fun reviewedData(name: String, ref: String, evidence: String, type: String = "data",
                         contributionScope: String? = null) =
            linkedMapOf<String, Any>(
                "type" to type, "name" to name, "bom-ref" to ref,
                "properties" to listOf(
                    mapOf("name" to "chagul:licenseReview", "value" to
                        if (contributionScope == null) "unresolved" else "scoped"),
                    mapOf("name" to "chagul:evidence", "value" to evidence)
                ) + listOfNotNull(contributionScope?.let {
                    mapOf("name" to "chagul:contributionScope", "value" to it)
                })
            )
        val bundledAssets = listOf(
            bundled("AOSP LatinIME-derived visuals", "vendored:aosp-latinime:127336e9f29d69607eab55982324b210279ae8c5", "https://android.googlesource.com/platform/packages/inputmethods/LatinIME", "Apache-2.0"),
            bundled("Google Material Symbols / Material Icons artwork", "vendored:material-icons", "https://github.com/google/material-design-icons", "Apache-2.0").apply {
                put("properties", listOf(
                    mapOf("name" to "chagul:adaptedFrom", "value" to "10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7"),
                    mapOf("name" to "chagul:modified", "value" to "2026-12-27")
                ) + vectorHashes(materialVectors))
            },
            bundled("Unicode CLDR emoji and symbol annotations", "vendored:unicode-cldr-annotations:49.0.0", "https://github.com/unicode-org/cldr-json", "Unicode-3.0").apply {
                // Account for the derived index here once. The category input is already listed below.
                put("description", "Search annotations and 4,241 English emoji aliases filtered by Unicode Emoji 18.0 categories.")
                put("properties", listOf(
                    mapOf("name" to "chagul:derivedAsset", "value" to "assets/common/emoji_shortcodes.json"),
                    mapOf("name" to "chagul:derivedSha256", "value" to "4ef47e08b13e8d862824b6b5b7b0734a1acfccb21a721f688295269538d92918")
                ))
            },
            bundled("Unicode Emoji and Character Database data", "vendored:unicode-ucd-emoji:18.0", "https://www.unicode.org/Public/18.0.0/", "Unicode-3.0"),
            bundled("Noto Color Emoji font", "vendored:noto-emoji:v2026-09-24-unicode18_0", "https://github.com/googlefonts/noto-emoji", "OFL-1.1")
                .apply { put("version", "2.057"); put("copyright", "Copyright 2022 Google Inc.") },
            reviewedData("Flux Keyboard picker adaptations", "vendored:flux-keyboard-code:2.0.0",
                "Kaomoji.kt, SymbolPages.kt, EmojiSkinTone.kt cite GPL-3.0. The or-later wording concerned an excluded collection. A comparison fork states GPL v3. Short passages in SymLayoutController.kt and SymbolSearch.kt match both comparison revisions. The Pastiera credit in SymLayoutController.kt remains. Plektra ad62d4eb adapted seven pages of 23 symbols. Both Flux comparisons agree on the symbol search and cell sections. Plektra later separated picker logic into PickerExtras.kt. In the public fork Flux-Sniffer-Mods added SymbolPages.kt in e2665313 and modified the existing Pastiera picker recorded in 9f60823c. Exact checkout and grant unverified.",
                type = "library").apply {
                    put("version", "2.0.0")
                    put("externalReferences", listOf(
                        mapOf("type" to "website", "url" to "https://github.com/Flux-Sniffer-Mods/Flux-Keyboard"),
                        mapOf("type" to "vcs", "url" to "https://github.com/simpleedev/Flux-Keyboard/tree/9394cad7f3d660d08781d7520af7725baa17a48f"),
                        mapOf("type" to "vcs", "url" to "https://github.com/simpleedev/Flux-Keyboard/tree/ed5e48dbbfefcd9aadb55563a6f4152dfff5f429")
                    ))
                },
            reviewedData("Chagul D1 artwork", "vendored:chagul-d1", "D1 launcher artwork with Cha, gul, 챠, 글 and a keyboard shape. Redistribution and editable sources under review."),
            reviewedData("Practice phrases, chats and tokens", "vendored:training-content",
                "Plektra distributes the 37 matching generated practice files under its project licence. Inputs and third-party rights remain under review. Dictionary-derived lists excluded.").apply {
                put("externalReferences", listOf(mapOf("type" to "documentation",
                    "url" to "https://raw.githubusercontent.com/pkb-rocks/plektra/fc54597c5492fe6682aac9816a4b9b14851ed8a9/docs/typing-training.md#generated-texts")))
            },
            reviewedData("Manual symbol shortcodes", "vendored:symbol-shortcodes",
                "assets/common/symbol_shortcodes.json. 142 manual aliases match Plektra 92a93573. They cover 115 symbols and are separate from the CLDR-derived emoji aliases. Plektra retained its root GPLv3 text from the parent revision. TypeQ25 8bb0c834 and astroboii47's Pastiera 6dd657ef share the same 141-name list. Pastiera PR 259 credits the earlier data. The rewrite retained 138 pairs, corrected ldquo, lsquo and rsquo, and added rdquo. Transfer direction and scope of the TypeQ25 emoji MIT notice for symbols remain unverified.").apply {
                put("hashes", listOf(mapOf("alg" to "SHA-256", "content" to "0bb929db518c189119bc259cb5044df2edfedfeacac55232281f5489b14e94b2")))
            },
            reviewedData("Emoji API availability table", "vendored:emoji-min-api",
                "assets/common/emoji/minApi.txt. Chagul compatibility policy P for API 29 and above. 2,717 exact sequences at seven thresholds use Unicode Emoji Test 18.0, DerivedAge and four AOSP Noto ligature observations. Explicit XK rule. E17.0 and E18.0 use runtime glyph checks. Compatibility with earlier behavior influenced the rules. Device support is not guaranteed. Holding-hands and handshake variants reflect earlier behavior. The generator uses derived tables. HeliBoard and Pastiera references describe the earlier comparison table.",
                contributionScope = "GPL-3.0-only applies solely to new contributions to the policy tools, table structure, rules and output that chnpro owns and can license. Unicode data retain Unicode License v3. Earlier contributions retain their terms.").apply {
                    put("hashes", listOf(mapOf("alg" to "SHA-256", "content" to "768687b46289fc23b5f36b7e1e859a94871f4edd8bdf011289a1726b2fcc7edc")))
                    put("externalReferences", listOf(
                        mapOf("type" to "website", "url" to "https://www.unicode.org/Public/18.0.0/emoji/emoji-test.txt"),
                        mapOf("type" to "website", "url" to "https://www.unicode.org/Public/18.0.0/ucd/DerivedAge.txt"),
                        mapOf("type" to "website", "url" to "https://android.googlesource.com/platform/external/noto-fonts/"),
                        mapOf("type" to "vcs", "url" to "https://github.com/HeliBorg/HeliBoard/tree/b903e10b126ea72bf70cc537d989ef5f2cb6cf31"),
                        mapOf("type" to "vcs", "url" to "https://github.com/pkb-rocks/plektra/commit/66864c4984d755da3f3defc62eb3b530ce144a98")
                    ))
                },
            linkedMapOf<String, Any>(
                "type" to "data", "name" to "Chagul interface drawings",
                "bom-ref" to "vendored:local-vectors",
                "description" to "Eight project drawings for keyboard and notes controls. Excludes launcher artwork.",
                "properties" to listOf(
                    mapOf("name" to "chagul:origin", "value" to "project-created"),
                    mapOf("name" to "chagul:drawn", "value" to "2026-12-27")
                ) + vectorHashes(projectVectors)
            ),
            linkedMapOf<String, Any>(
                "type" to "data", "name" to "Chagul Titan 2 caption bar illustrations",
                "bom-ref" to "vendored:tutorial-captions",
                "description" to "Two project drawings for tutorial_titan2_ime_caption_bar_with and _without.",
                "properties" to listOf(
                    mapOf("name" to "chagul:origin", "value" to "project-created"),
                    mapOf("name" to "chagul:drawn", "value" to "2026-12-27"),
                    mapOf("name" to "chagul:withSha256", "value" to "6679944baf6a8cac57a263518f5ada1215aef3a8756dbd15beb476b5837eaf60"),
                    mapOf("name" to "chagul:withoutSha256", "value" to "2324676b7c41b2dbaedba3b62e9eb720108d77479530b74a5bb682d46aa127c1")
                )
            ),
            reviewedData("Keyboard configuration and rules", "vendored:keyboard-tables",
                "Bundled layouts, locale mapping, device profiles, mappings, variations, defaults and correction rules. Excludes French locale mapping, the Italian and French default correction tables and the bundled Armenian phonetic layout. Check individual upstream inputs."),
            reviewedData("Offline dictionary catalog", "vendored:dictionary-catalog",
                "Only dictionary_catalog.json metadata for 18 entries. Used for local matching and backup references. No dictionary files, online refresh or in-app downloads in this edition. New names for 18 entries and filenames for 17 short descriptions. Scottish Gaelic retains an empty description. All 126 technical values from the retained Plektra v2 entries are unchanged.",
                contributionScope = "GPL-3.0-only applies solely to new display text that chnpro owns and can license. Upstream technical fields and dictionary files are outside this grant.").apply {
                    put("hashes", listOf(mapOf("alg" to "SHA-256", "content" to "d2a4fa9dc681cd49b7a7bb3fdfe93f645c2293236cdda0744c482ff55a217343")))
                },
            reviewedData("Unihertz vendor parcel parser adaptation", "vendored:parcel-parser",
                "UnihertzVendorParcel.kt matches Plektra 21c7202e after port 57ca28bb from #124 via PhysiBoard. Exact source checkout and separate terms unverified.",
                type = "library").apply {
                put("externalReferences", listOf(mapOf("type" to "vcs",
                    "url" to "https://github.com/pkb-rocks/plektra/commit/57ca28bb203eb27d6f736d0abe323036b1057a03")))
            },
        )
        // OkHttp embeds the compressed list under separate terms. Hash its entry, not the enclosing JAR.
        val suffixRef = "vendored:okhttp-public-suffix-list"
        val suffix = bundled("Compressed Public Suffix List", suffixRef,
            "https://raw.githubusercontent.com/publicsuffix/list/a312abe0e11421aff8fe909a5e02f36b7c5d28de/public_suffix_list.dat", "MPL-2.0").apply {
            put("hashes", listOf(mapOf("alg" to "SHA-256", "content" to publicSuffixHash.get())))
            put("properties", listOf(
                mapOf("name" to "chagul:archiveEntry", "value" to "okhttp3/internal/publicsuffix/publicsuffixes.gz"),
                mapOf("name" to "chagul:snapshotDate", "value" to "2023-02-15"),
                mapOf("name" to "chagul:sourceSha256", "value" to "e8b273972eb5a70e888bd3e7d7c5b9b04e600a59d69def9136a74d70ae6fcdd3"),
                mapOf("name" to "chagul:uncompressedSha256", "value" to "5beda335cfa1a9a9f84c4d17f2267ad7304c3c23d14d41256032d78db274431f")
            ))
        }
        val components = libraries + bundledAssets + suffix
        val dataRefs = bundledAssets.map { it.getValue("bom-ref").toString() }
        val allRefs = refs.values + dataRefs + suffixRef
        check(allRefs.distinct().size == allRefs.size && graph.get().keys == refs.keys) {
            "Duplicate or missing SBOM reference"
        }
        val dependencies = graph.get().toSortedMap().map { (key, children) ->
            val targets = children.map { refs.getValue(it) } + when (key) {
                "app" -> dataRefs
                "com.squareup.okhttp3:okhttp:4.11.0" -> listOf(suffixRef)
                else -> emptyList()
            }
            mapOf("ref" to refs.getValue(key), "dependsOn" to targets.sorted())
        } + (dataRefs + suffixRef).map { mapOf("ref" to it, "dependsOn" to emptyList<String>()) }
        val properties = info.filterKeys { it != "product" && it != "versionName" }
            .toSortedMap().map { (name, value) -> mapOf("name" to name, "value" to value) }
        val bom = linkedMapOf<String, Any>(
            "bomFormat" to "CycloneDX", "specVersion" to "1.6", "version" to 1,
            "metadata" to mapOf("component" to mapOf(
                "type" to "application", "name" to info.getValue("product"), "version" to versionName,
                "bom-ref" to appRef, "purl" to appRef, "properties" to properties,
                "licenses" to listOf(mapOf("license" to mapOf("id" to "GPL-3.0-only")))
            )),
            "components" to components, "dependencies" to dependencies
        )
        val directory = outputDirectory.get().asFile.apply { mkdirs() }
        val target = directory.resolve("plektra-sbom.cdx.json")
        check(directory.listFiles()?.all { it == target } == true) { "Unexpected generated asset" }
        val temp = temporaryDir.resolve(target.name)
        temp.writeText(JsonOutput.prettyPrint(JsonOutput.toJson(bom)) + "\n")
        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        checksum.writeText(RuntimeModules.sha256(target) + "\n")
    }
}

abstract class MockitoInstrumentationArguments : CommandLineArgumentProvider {
    @get:Classpath
    abstract val agent: ConfigurableFileCollection

    override fun asArguments() = listOf("-javaagent:${agent.singleFile.absolutePath}")
}

abstract class RobolectricOfflineArguments : CommandLineArgumentProvider {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val runtimeDir: DirectoryProperty

    override fun asArguments() = listOf(
        "-Drobolectric.offline=true",
        "-Drobolectric.dependency.dir=${runtimeDir.get().asFile.absolutePath}"
    )
}

val mockitoVersion = "5.11.0"
val mockitoInstrumentation = configurations.create("mockitoInstrumentation") {
    isCanBeConsumed = false
}

// Each android-all-instrumented version shares group:module, so resolve each SDK separately to prevent
// Gradle conflict resolution from collapsing them to a single version.
val robolectricRuntimeConfigurations = listOf(29, 30, 31, 32, 33, 34).associateWith { sdk ->
    configurations.create("robolectricRuntimeSdk$sdk") {
        isCanBeConsumed = false
        isTransitive = false
    }
}

val robolectricRuntimeDir = layout.buildDirectory.dir("robolectric-runtime")
val prepareRobolectricRuntime = tasks.register<Sync>("prepareRobolectricRuntime") {
    robolectricRuntimeConfigurations.values.forEach { from(it) }
    into(robolectricRuntimeDir)
}

val debugSbom = providers.gradleProperty("CHAGUL_DEBUG_SBOM").orNull?.let {
    it.toBooleanStrictOrNull() ?: throw GradleException("CHAGUL_DEBUG_SBOM must be true or false")
} ?: false

fun versionCodeProperty(name: String): Int? = providers.gradleProperty(name).orNull?.let {
    it.toIntOrNull()?.takeIf { code -> code > 0 } ?: throw GradleException("Invalid $name")
}

android {
    namespace = "rocks.pkb.plektra"
    compileSdk = 36

    // Independent development sequence. The first signed release code is undecided.
    val developmentCode = versionCodeProperty("CHAGUL_VERSION_CODE") ?: 2
    defaultConfig {
        applicationId = "io.github.chnpro.chagul"
        minSdk = 29
        targetSdk = 36
        versionCode = developmentCode
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "PRODUCT_NAME", "\"Chagul 챠글\"")
        buildConfigField("String", "UPSTREAM_VERSION", "\"26.09\"")
        buildConfigField("String", "GIT_COMMIT", "\"\"")
        buildConfigField("String", "GIT_DIRTY", "\"unknown\"")
        // Planned manual release repository. No live download or polling.
        buildConfigField("String", "GITHUB_REPOSITORY", "\"chnpro/chagul\"")
        buildConfigField("boolean", "ENABLE_GITHUB_UPDATE_CHECKS", "false")
        buildConfigField("String", "TYPING_TRAINING_UPLOAD_URL", "\"\"")
        buildConfigField("String", "TYPING_TRAINING_AGE_RECIPIENT", "\"\"")
    }

    flavorDimensions += "channel"
    productFlavors {
        create("stableNoAccessibility") {
            dimension = "channel"
            buildConfigField("String", "RELEASE_CHANNEL", "\"stable\"")
            buildConfigField("String", "DISTRIBUTION_CHANNEL", "\"direct\"")
            buildConfigField("String", "APK_VARIANT", "\"no-accessibility\"")
            buildConfigField("boolean", "IS_FDROID_BUILD", "false")
            buildConfigField("boolean", "ENABLE_ACCESSIBILITY_SERVICE", "false")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            vcsInfo.include = false
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isDebuggable = false
        }
    }

    androidResources {
        // The emoji font stays uncompressed so Android can map it instead of copying 11 MB.
        noCompress += "ttf"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Gradle's 512 MB default runs out on the full Robolectric suite (OutOfMemoryError mid-run).
            it.maxHeapSize = "2g"
            // Load instrumentation at startup instead of relying on OS/JDK self-attach support.
            it.jvmArgumentProviders.add(objects.newInstance<MockitoInstrumentationArguments>().apply {
                agent.from(mockitoInstrumentation.filter { file -> file.name.startsWith("byte-buddy-agent-") })
            })
            // Serve Robolectric's preinstrumented android-all jars from Gradle's dependency cache so test JVMs stay offline.
            it.jvmArgumentProviders.add(objects.newInstance<RobolectricOfflineArguments>().apply {
                runtimeDir.fileProvider(prepareRobolectricRuntime.map { task -> task.destinationDir })
            })
        }
    }
}

// Consume the actual output and the same public fields as BuildConfig. Never serialize
// the entire field map: debug Git data and unrelated configuration are private.
androidComponents.onVariants { variant ->
    val variantName = variant.name
    val title = variantName.replaceFirstChar { it.uppercase() }
    val flavor = checkNotNull(variant.flavorName)
    val kind = checkNotNull(variant.buildType)
    val includeSbom = kind == "release" || debugSbom
    val output = variant.outputs.single()
    val configFields = checkNotNull(variant.buildConfigFields)
    configFields.put("BUILD_VARIANT", BuildConfigField("String", "\"$variantName\"", null))
    configFields.put("SBOM_ENABLED", BuildConfigField("boolean", includeSbom.toString(), null))
    val publicInfo = objects.mapProperty(String::class.java, String::class.java)
    publicInfo.put("android:applicationId", variant.applicationId)
    publicInfo.put("android:versionCode", output.versionCode.map { it.toString() })
    publicInfo.put("versionName", output.versionName)
    publicInfo.put("android:flavor", flavor)
    publicInfo.put("android:buildType", kind)
    publicInfo.putAll(configFields.map { values ->
        fun value(key: String) = values.getValue(key).value.toString().removeSurrounding("\"")
        mapOf(
            "product" to value("PRODUCT_NAME"),
            "plektra:upstreamVersion" to value("UPSTREAM_VERSION"),
            "android:variant" to value("BUILD_VARIANT"),
            "plektra:releaseChannel" to value("RELEASE_CHANNEL"),
            "plektra:distributionChannel" to value("DISTRIBUTION_CHANNEL"),
            "plektra:apkVariant" to value("APK_VARIANT"),
            "plektra:fdroid" to value("IS_FDROID_BUILD"),
            "plektra:accessibility" to value("ENABLE_ACCESSIBILITY_SERVICE")
        )
    })

    val infoTask = tasks.register<RecordBuildInfo>("record${title}BuildInfo") {
        fields.putAll(publicInfo)
        fields.put("gitCommit", "")
        fields.put("gitDirty", "unknown")
        fields.put("gitSource", "unavailable")
        fields.put("sbomEnabled", includeSbom.toString())
        record.set(layout.buildDirectory.file("private/build-info/$variantName.json"))
    }
    variant.lifecycleTasks.registerPreBuild(infoTask)
    if (!includeSbom) return@onVariants

    val runtime = variant.runtimeConfiguration.incoming
    val runtimeArtifacts = runtime.artifacts.resolvedArtifacts
    val resolved = runtime.resolutionResult.rootComponent.zip(runtimeArtifacts) { root, files ->
        RuntimeModules.graph(root, files.map { RuntimeModules.coordinate(it.id.componentIdentifier) }.toSet())
    }
    val sbom = tasks.register<GenerateReleaseSbom>("generate${title}Sbom") {
        receipt.set(layout.buildDirectory.file("private/sbom/$variantName.sha256"))
        val drawable = layout.projectDirectory.dir("src/main/res/drawable")
        materialVectors.from(listOf(
            "backspace_24.xml", "content_cut_24.xml", "content_paste_24.xml",
            "expansion_panels_24.xml", "ic_baseline_mic_24.xml", "ic_emoji_emotions_24.xml",
            "ic_globe_24.xml", "ic_ime_switcher.xml", "ic_keyboard_24.xml",
            "ic_lightbulb_24.xml", "ic_notes_add.xml", "ic_notes_back.xml",
            "ic_notes_bold.xml", "ic_notes_checklist.xml", "ic_notes_code.xml",
            "ic_notes_code_block.xml", "ic_notes_document.xml", "ic_notes_edit.xml",
            "ic_notes_italic.xml", "ic_notes_link.xml", "ic_notes_list.xml",
            "ic_notes_more.xml", "ic_notes_numbered.xml", "ic_notes_preview.xml",
            "ic_notes_quote.xml", "ic_notes_strike.xml", "ic_redo_24.xml",
            "ic_search_24.xml", "ic_undo_24.xml", "translate_24.xml",
        ).map { drawable.file(it) })
        projectVectors.from(listOf(
            "ic_kaomoji_24.xml", "ic_minimal_ui_24.xml", "ic_nav_mode_status.xml",
            "ic_notes_heading.xml", "ic_notes_split.xml", "ic_notes_table.xml",
            "ic_status_modifier_sym.xml", "modifier_keys_24.xml",
        ).map { drawable.file(it) })
        metadata.set(publicInfo)
        graph.set(resolved)
        hashes.set(runtimeArtifacts.map { RuntimeModules.hashes(it) })
        publicSuffixHash.set(runtimeArtifacts.map { files ->
            val jar = files.filter {
                RuntimeModules.coordinate(it.id.componentIdentifier) == "com.squareup.okhttp3:okhttp:4.11.0"
            }.map { it.file }.distinct().single()
            ZipFile(jar).use { zip ->
                val entry = checkNotNull(zip.getEntry("okhttp3/internal/publicsuffix/publicsuffixes.gz"))
                val data = zip.getInputStream(entry).use { it.readBytes() }
                MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            }
        })
        outputDirectory.set(layout.buildDirectory.dir("generated/sbom/$variantName/assets"))
    }
    checkNotNull(variant.sources.assets).addGeneratedSourceDirectory(sbom, GenerateReleaseSbom::outputDirectory)
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation("androidx.window:window:1.5.1")
    implementation("io.noties.markwon:core:4.6.2")
    implementation("io.noties.markwon:ext-tables:4.6.2")
    implementation("io.noties.markwon:ext-tasklist:4.6.2")
    implementation("io.noties.markwon:ext-strikethrough:4.6.2")
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.11.0")
    // X25519 for age-format encryption of shared typing-training sessions (minSdk < 33 lacks XDH)
    implementation("com.google.crypto.tink:tink-android:1.13.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // RecyclerView per performance ottimali nella griglia emoji
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Emoji2 per supporto emoji future-proof
    implementation("androidx.emoji2:emoji2:1.4.0")
    implementation("androidx.emoji2:emoji2-views:1.4.0")
    implementation("androidx.emoji2:emoji2-views-helper:1.4.0")
    // Kotlinx Serialization for dictionary optimization
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-cbor:1.6.3")
    // Shizuku for ADB shell access
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation(libs.junit)
    testImplementation("com.squareup.okhttp3:mockwebserver:4.11.0")
    testImplementation(libs.robolectric)
    testImplementation("org.mockito:mockito-core:$mockitoVersion")
    // Debug unit tests drive real Compose settings screens under Robolectric (ComponentActivity comes from ui-test-manifest).
    testDebugImplementation(platform(libs.androidx.compose.bom))
    testDebugImplementation(libs.androidx.ui.test.junit4)
    // Resolve the agent from Mockito's own dependency graph to keep both versions aligned.
    add(mockitoInstrumentation.name, "org.mockito:mockito-core:$mockitoVersion")
    // Pre-resolve the exact Robolectric preinstrumented android-all jars used by @Config(sdk = [29..34]).
    add(robolectricRuntimeConfigurations.getValue(29).name, libs.robolectric.android.all.sdk29)
    add(robolectricRuntimeConfigurations.getValue(30).name, libs.robolectric.android.all.sdk30)
    add(robolectricRuntimeConfigurations.getValue(31).name, libs.robolectric.android.all.sdk31)
    add(robolectricRuntimeConfigurations.getValue(32).name, libs.robolectric.android.all.sdk32)
    add(robolectricRuntimeConfigurations.getValue(33).name, libs.robolectric.android.all.sdk33)
    add(robolectricRuntimeConfigurations.getValue(34).name, libs.robolectric.android.all.sdk34)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
