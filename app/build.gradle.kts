plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Version: -PversionName=1.2.3 -PversionCode=10203 (set by the release workflow from the tag).
val appVersionName: String = providers.gradleProperty("versionName").getOrElse("0.1.0-dev")
val appVersionCode: Int = providers.gradleProperty("versionCode").map(String::toInt).getOrElse(1)

// Logx minimum level compiled into BuildConfig.LOG_LEVEL.
val debugLogLevel: String = providers.gradleProperty("sleeptimer.logLevel").getOrElse("DEBUG").trim().uppercase()
val releaseLogLevel: String = providers.gradleProperty("sleeptimer.releaseLogLevel").getOrElse("WARN").trim().uppercase()
val logLevels = listOf("VERBOSE", "DEBUG", "INFO", "WARN", "ERROR")
for ((property, level) in listOf("sleeptimer.logLevel" to debugLogLevel, "sleeptimer.releaseLogLevel" to releaseLogLevel)) {
    // A typo must not silently turn on verbose logging in a release build.
    if (level !in logLevels) throw GradleException("$property must be one of ${logLevels.joinToString()}, not '$level'.")
}

// Release signing comes only from environment variables. Keystores and passwords never live in the repository.
val signingStoreFile: String? = providers.environmentVariable("SIGNING_STORE_FILE").orNull
val signingStorePassword: String? = providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull
val signingKeyAlias: String? = providers.environmentVariable("SIGNING_KEY_ALIAS").orNull
val signingKeyPassword: String? = providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull
val hasReleaseSigning: Boolean = listOf(signingStoreFile, signingStorePassword, signingKeyAlias, signingKeyPassword)
    .all { !it.isNullOrBlank() }
// -Psleeptimer.requireReleaseSigning=true makes a missing key fail the build instead of silently producing a
// debug-signed release (for signing locally with the real key).
val requireReleaseSigning: Boolean = providers.gradleProperty("sleeptimer.requireReleaseSigning")
    .map(String::toBoolean).getOrElse(false)
// -Psleeptimer.unsignedRelease=true builds an unsigned release APK. The release workflow uses it and signs the
// APK with apksigner in a separate job, so the signing secrets never reach Gradle, its plugins or dependencies.
val unsignedRelease: Boolean = providers.gradleProperty("sleeptimer.unsignedRelease")
    .map(String::toBoolean).getOrElse(false)

if (requireReleaseSigning && unsignedRelease) {
    throw GradleException("sleeptimer.requireReleaseSigning and sleeptimer.unsignedRelease cannot both be true.")
}
if (requireReleaseSigning && !hasReleaseSigning) {
    throw GradleException(
        "Release signing is required, but SIGNING_STORE_FILE, SIGNING_STORE_PASSWORD, " +
            "SIGNING_KEY_ALIAS or SIGNING_KEY_PASSWORD is not set.",
    )
}

android {
    namespace = "io.github.sproor.sleeptimer"
    // API 37 (Android 17) with minor release 2: Compose 1.13 needs compileSdk 37.1 or later.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "io.github.sproor.sleeptimer"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(requireNotNull(signingStoreFile))
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "LOG_LEVEL", "\"$debugLogLevel\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            buildConfigField("String", "LOG_LEVEL", "\"$releaseLogLevel\"")
            signingConfig = when {
                unsignedRelease -> null
                hasReleaseSigning -> signingConfigs.getByName("release")
                else -> {
                    logger.warn(
                        "WARNING: SIGNING_* environment variables are not set. " +
                            "The release APK is signed with the debug key and must not be published.",
                    )
                    signingConfigs.getByName("debug")
                }
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.glance.appwidget)
    // Glance needs WorkManager. Its own 2.7.1 loses the Room database constructor to R8, so the release
    // build crashed at startup; the current WorkManager ships keep rules that work with R8 full mode.
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
