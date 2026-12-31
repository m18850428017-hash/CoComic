plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.copycu.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.copycu"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "1.3.0-beta3"
    }

    signingConfigs {
        create("release") {
            storeFile = file("copycu-release.jks")
            storePassword = "copycu123456"
            keyAlias = "copycu"
            keyPassword = "copycu123456"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    implementation(project(":app"))
}
