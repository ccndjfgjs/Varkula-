plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Версия задаётся при выпуске релиза (см. .github/workflows/release.yml); локально — значения по умолчанию.
val releaseVersionName: String = System.getenv("VARKULA_VERSION_NAME") ?: "0.1.0"
val releaseVersionCode: Int = System.getenv("VARKULA_VERSION_CODE")?.toIntOrNull() ?: 1

android {
    namespace = "com.varkula.app"
    compileSdk = 35

    // Android Lint: детектор NullSafeMutableLiveData падает на Kotlin 2.1 / AGP 8.7.3
    // (IncompatibleClassChangeError в androidx.lifecycle.lint.NonNullableMutableLiveDataDetector).
    lint {
        disable += "NullSafeMutableLiveData"
    }

    defaultConfig {
        applicationId = "com.varkula.app"
        minSdk = 26
        targetSdk = 35
        versionCode = releaseVersionCode
        versionName = releaseVersionName
    }

    // Постоянный ключ подписи: обновления ставятся поверх установленной версии только с тем же ключом.
    // Файл восстанавливается из секрета RELEASE_KEYSTORE_B64 в CI; без него релиз подписывается отладочным ключом.
    signingConfigs {
        create("release") {
            val path = System.getenv("VARKULA_KEYSTORE_PATH")
            if (path != null) {
                storeFile = file(path)
                storeType = "pkcs12"
                storePassword = System.getenv("VARKULA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VARKULA_KEY_ALIAS") ?: "varkula"
                keyPassword = System.getenv("VARKULA_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (System.getenv("VARKULA_KEYSTORE_PATH") != null) {
                signingConfig = signingConfigs.getByName("release")
            } else {
                signingConfig = signingConfigs.getByName("debug")
            }
            isMinifyEnabled = false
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

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.core:core-ktx:1.13.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    testImplementation("junit:junit:4.13.2")
    // Папка проекта на устройстве (Storage Access Framework)
    implementation("androidx.documentfile:documentfile:1.0.1")

    // Движок Firefox (Gecko) для встроенного браузера.
    implementation("org.mozilla.geckoview:geckoview-omni:141.0.20250806102122")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
}
