package rocks.pkb.plektra

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KrBuildInfoTest {
    @Test fun productAndBaseDoNotFollowAnApkVersionOverride() {
        assertEquals("Chagul 챠글", BuildConfig.PRODUCT_NAME)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
        assertEquals("26.09", BuildConfig.UPSTREAM_VERSION)
        assertEquals("Chagul 챠글 v${BuildConfig.VERSION_NAME}", BuildInfo.getBuildInfoString())
        assertEquals(BuildConfig.FLAVOR + BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() },
            BuildConfig.BUILD_VARIANT)
    }

    @Test fun diagnosticsAndSbomDescribeTheSameBuildWithoutGitOrDeviceData() {
        val debug = BuildInfo.debugFields()
        val props = BuildInfo.sbomProperties
        assertEquals(BuildConfig.APPLICATION_ID, debug["package"])
        assertEquals(BuildConfig.VERSION_CODE.toString(), debug["version_code"])
        assertEquals(BuildConfig.VERSION_NAME, debug["version_name"])
        assertEquals(BuildConfig.PRODUCT_NAME, debug["product"])
        val pairs = mapOf(
            "package" to "android:applicationId", "build_type" to "android:buildType",
            "flavor" to "android:flavor", "version_code" to "android:versionCode",
            "build_variant" to "android:variant",
            "upstream_version" to "plektra:upstreamVersion", "release_channel" to "plektra:releaseChannel",
            "distribution_channel" to "plektra:distributionChannel", "apk_variant" to "plektra:apkVariant",
            "fdroid_build" to "plektra:fdroid"
        )
        assertEquals(pairs.keys + setOf("product", "version_name"), debug.keys)
        assertEquals(pairs.values.toSet() + "plektra:accessibility", props.keys)
        pairs.forEach { (field, property) -> assertEquals(debug.getValue(field), props.getValue(property)) }
        assertEquals(BuildConfig.ENABLE_ACCESSIBILITY_SERVICE.toString(), props["plektra:accessibility"])
    }

    @Test fun privateProvenanceAndDisabledServicesStayWithinPolicy() {
        assertFalse(BuildConfig.ENABLE_GITHUB_UPDATE_CHECKS)
        assertEquals("", BuildConfig.TYPING_TRAINING_UPLOAD_URL)
        if (BuildConfig.BUILD_TYPE == "release") {
            assertTrue(BuildConfig.SBOM_ENABLED)
            assertEquals("chnpro/chagul", BuildConfig.GITHUB_REPOSITORY)
            assertEquals("", BuildConfig.GIT_COMMIT)
            assertEquals("unknown", BuildConfig.GIT_DIRTY)
        } else {
            assertTrue(BuildConfig.GIT_DIRTY in setOf("true", "false", "unknown"))
            assertTrue(BuildConfig.GIT_COMMIT.isEmpty() ||
                BuildConfig.GIT_COMMIT.matches(Regex("[0-9a-f]{40}([0-9a-f]{24})?")))
        }
    }
}
