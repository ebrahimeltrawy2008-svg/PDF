plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val signingKeystorePath: String? = System.getenv("KEYSTORE_PATH")
val hasSharedKey: Boolean = signingKeystorePath != null && file(signingKeystorePath).exists()

android {
    namespace = "com.studynotes.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.studynotes.app"
        minSdk = 26
        targetSdk = 34
        // Every CI run gets a higher versionCode, so a new build always installs over the previous one.
        val runNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = runNumber
        // The name of the release comes from the workflow, which counts the releases of the current
        // line (1.1.0, 1.1.1, 1.1.2, ...). A local build without that variable keeps the old name.
        val releaseName = System.getenv("RELEASE_VERSION")?.trim()?.takeIf { it.isNotEmpty() }
        versionName = releaseName ?: "1.0.$runNumber"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    // The signing key is NOT stored in the repository. GitHub Actions restores it from repository secrets and
    // passes it in through environment variables, so every build (debug and release) is signed with the same
    // private key and installs over the previous one. Without those variables (a fork, a local build) Gradle
    // falls back to its temporary debug key and the build still works.
    signingConfigs {
        if (hasSharedKey) {
            create("shared") {
                storeFile = file(signingKeystorePath!!)
                storeType = "pkcs12"
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    val appSigning = if (hasSharedKey) signingConfigs.getByName("shared") else signingConfigs.getByName("debug")

    buildTypes {
        debug {
            isMinifyEnabled = false
            signingConfig = appSigning
        }
        release {
            signingConfig = appSigning
            // Shrinking stays off: Gson and Room read classes by reflection and would need keep rules first.
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            keepDebugSymbols += "**/*.so"
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.google.code.gson:gson:2.10.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
