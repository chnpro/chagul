package rocks.pkb.plektra

/** Public build identity. Git provenance stays out of the UI, diagnostic headers and SBOM. */
object BuildInfo {
    internal val upstreamVersion = BuildConfig.UPSTREAM_VERSION

    fun getBuildInfoString(versionLabel: String = "v${BuildConfig.VERSION_NAME}"): String =
        "${BuildConfig.PRODUCT_NAME} $versionLabel"

    internal val sbomProperties = mapOf(
        "android:applicationId" to BuildConfig.APPLICATION_ID,
        "android:versionCode" to BuildConfig.VERSION_CODE.toString(),
        "android:variant" to BuildConfig.BUILD_VARIANT,
        "android:flavor" to BuildConfig.FLAVOR,
        "android:buildType" to BuildConfig.BUILD_TYPE,
        "plektra:upstreamVersion" to BuildConfig.UPSTREAM_VERSION,
        "plektra:releaseChannel" to BuildConfig.RELEASE_CHANNEL,
        "plektra:distributionChannel" to BuildConfig.DISTRIBUTION_CHANNEL,
        "plektra:apkVariant" to BuildConfig.APK_VARIANT,
        "plektra:fdroid" to BuildConfig.IS_FDROID_BUILD.toString(),
        "plektra:accessibility" to BuildConfig.ENABLE_ACCESSIBILITY_SERVICE.toString()
    )

    internal fun debugFields() = linkedMapOf(
        "package" to BuildConfig.APPLICATION_ID,
        "version_name" to BuildConfig.VERSION_NAME,
        "version_code" to BuildConfig.VERSION_CODE.toString(),
        "build_type" to BuildConfig.BUILD_TYPE,
        "flavor" to BuildConfig.FLAVOR,
        "release_channel" to BuildConfig.RELEASE_CHANNEL,
        "product" to BuildConfig.PRODUCT_NAME,
        "upstream_version" to BuildConfig.UPSTREAM_VERSION,
        "build_variant" to BuildConfig.BUILD_VARIANT,
        "distribution_channel" to BuildConfig.DISTRIBUTION_CHANNEL,
        "apk_variant" to BuildConfig.APK_VARIANT,
        "fdroid_build" to BuildConfig.IS_FDROID_BUILD.toString()
    )
}
