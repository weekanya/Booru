import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.booru.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.booru.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 15
        versionName = "7.0"
    }

    signingConfigs {
        create("release") {
            val signingPropsFile = rootProject.file("signing.properties")
            val signingProps = Properties().apply {
                if (signingPropsFile.exists()) {
                    FileInputStream(signingPropsFile).use { load(it) }
                }
            }

            val keyStorePath = providers.environmentVariable("BOORU_KEYSTORE_PATH")
                .orElse(providers.gradleProperty("BOORU_KEYSTORE_PATH"))
                .orNull ?: signingProps.getProperty("BOORU_KEYSTORE_PATH") ?: "release.jks"

            val storePass = providers.environmentVariable("BOORU_KEYSTORE_PASSWORD")
                .orElse(providers.gradleProperty("BOORU_KEYSTORE_PASSWORD"))
                .orNull ?: signingProps.getProperty("BOORU_KEYSTORE_PASSWORD")

            val alias = providers.environmentVariable("BOORU_KEY_ALIAS")
                .orElse(providers.gradleProperty("BOORU_KEY_ALIAS"))
                .orNull ?: signingProps.getProperty("BOORU_KEY_ALIAS")

            val keyPass = providers.environmentVariable("BOORU_KEY_PASSWORD")
                .orElse(providers.gradleProperty("BOORU_KEY_PASSWORD"))
                .orNull ?: signingProps.getProperty("BOORU_KEY_PASSWORD")

            val isReleaseRequested = gradle.startParameter.taskNames.any { it.contains("Release", ignoreCase = true) }

            if (storePass != null && alias != null && keyPass != null && file(keyStorePath).exists()) {
                storeFile = file(keyStorePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            } else if (isReleaseRequested) {
                val missing = mutableListOf<String>()
                if (!file(keyStorePath).exists()) missing.add("Keystore file '$keyStorePath' not found")
                if (storePass == null) missing.add("BOORU_KEYSTORE_PASSWORD is not set")
                if (alias == null) missing.add("BOORU_KEY_ALIAS is not set")
                if (keyPass == null) missing.add("BOORU_KEY_PASSWORD is not set")
                throw GradleException("Release signing credentials are missing:\n" + missing.joinToString("\n") { " - $it" } + "\nConfigure BOORU_KEYSTORE_PATH, BOORU_KEYSTORE_PASSWORD, BOORU_KEY_ALIAS, and BOORU_KEY_PASSWORD via environment variables, gradle.properties, or signing.properties.")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }

    packaging {
        dex {
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    implementation("io.github.panpf.zoomimage:zoomimage-compose-coil3:1.7.0")
    implementation("io.coil-kt.coil3:coil-gif:3.7.0")
    implementation("io.coil-kt.coil3:coil-video:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
    implementation("androidx.media3:media3-exoplayer:1.11.2")
    implementation("androidx.media3:media3-ui:1.11.2")
    implementation("androidx.media3:media3-datasource:1.11.2")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.2")
    implementation("androidx.media3:media3-database:1.11.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("com.google.android.material:material:1.14.0")

    val roomVersion = "2.8.5"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    implementation("org.jsoup:jsoup:1.24.1")

    implementation("androidx.security:security-crypto:1.1.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20261213")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.xerial:sqlite-jdbc:3.55.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
