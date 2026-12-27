plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.firetv.cleaner"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.firetv.cleaner"
        minSdk = 26
        targetSdk = 36
        versionCode = 26
        versionName = "1.25"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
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
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("dev.mobile:dadb:2.0.0")
}

// Bundle the Clean Home TV launcher APK inside this tablet app, so the tablet can install it
// to the TV over ADB without any other file or computer.
val copyCleanHomeApk by tasks.registering(Copy::class) {
    dependsOn(":clean-home:assembleDebug")
    from(rootProject.layout.projectDirectory.file("clean-home/build/outputs/apk/debug/clean-home-debug.apk"))
    into(layout.projectDirectory.dir("src/main/assets"))
    rename { "clean-home.apk" }
}

tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach {
    dependsOn(copyCleanHomeApk)
}
