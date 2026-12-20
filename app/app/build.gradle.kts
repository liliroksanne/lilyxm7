plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.lilyxm7.vitara"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lilyxm7.vitara"
        minSdk = 26
        targetSdk = 35
        versionCode = 116
        versionName = "2.89.0"
    }

    base {
        archivesName.set("LilyXM7-Vitara-v${android.defaultConfig.versionName}")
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
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.media:media:1.7.0")
    implementation("com.github.mik3y:usb-serial-for-android:3.8.1")
    testImplementation("junit:junit:4.13.2")
}

val copyApkTargetDir = file("G:/Mi unidad/androidapps/lilyxm7")

tasks.register("copyApksToDrive") {
    doLast {
        val apkDirs = listOf(
            layout.buildDirectory.dir("outputs/apk/debug").get().asFile,
            layout.buildDirectory.dir("outputs/apk/release").get().asFile
        )
        val apks = apkDirs.flatMap { dir ->
            dir.listFiles()?.filter { it.extension.equals("apk", ignoreCase = true) } ?: emptyList()
        }
        if (apks.isEmpty()) return@doLast
        if (!copyApkTargetDir.exists() && !copyApkTargetDir.mkdirs()) {
            logger.warn("No se pudo crear la carpeta destino: ${copyApkTargetDir.absolutePath}")
            return@doLast
        }
        apks.forEach { apk ->
            apk.copyTo(file("${copyApkTargetDir.absolutePath}/${apk.name}"), overwrite = true)
            println("APK copiado a: ${copyApkTargetDir.absolutePath}/${apk.name}")
        }
    }
}

afterEvaluate {
    tasks.findByName("assembleDebug")?.finalizedBy("copyApksToDrive")
    tasks.findByName("assembleRelease")?.finalizedBy("copyApksToDrive")
}
