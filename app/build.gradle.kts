plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

val flutterTrial = providers.gradleProperty("flutterTaskDetail").orNull == "true"
val flutterArchitectures = if (flutterTrial) {
    val supportedAbis = mapOf(
        "armeabi-v7a" to "android-arm",
        "arm64-v8a" to "android-arm64",
        "x86_64" to "android-x64",
    )
    val selectedAbi = providers.gradleProperty("flutterAbi").orNull
    if (selectedAbi == null) {
        supportedAbis
    } else {
        val target = requireNotNull(supportedAbis[selectedAbi]) {
            "Unsupported flutterAbi '$selectedAbi'. Use ${supportedAbis.keys.joinToString()}."
        }
        mapOf(selectedAbi to target)
    }
} else {
    emptyMap()
}

android {
    namespace = "com.luckyagent.android"
    compileSdk = 35
    if (flutterTrial) ndkVersion = "28.2.13676358"

    defaultConfig {
        // UI tests use a disposable package so Gradle cleanup cannot remove a user's debug app.
        applicationId = if (providers.gradleProperty("isolatedUiTest").orNull == "true")
            "com.luckyagent.android.uitest" else "com.luckyagent.android"
        if (flutterTrial) {
            applicationId = "$applicationId.m1"
            ndk.abiFilters.addAll(flutterArchitectures.keys)
        }
        buildConfigField("boolean", "FLUTTER_TASK_DETAIL", flutterTrial.toString())
        minSdk = 26
        targetSdk = 35
        versionCode = 70
        versionName = "0.1.83"
        buildConfigField("String", "DEFAULT_API_BASE", "\"http://10.0.2.2:9090\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        create("qa") {
            val release = getByName("release")
            initWith(release)
            isShrinkResources = release.isShrinkResources
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
            signingConfig = signingConfigs.getByName("debug")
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
    sourceSets["main"].java.srcDir(if (flutterTrial) "src/flutter/java" else "src/native/java")
    packaging {
        if (flutterTrial) jniLibs.excludes += "**/libVkLayer_khronos_validation.so"
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("qa")) { variant ->
        // Keep QA on the test certificate when AGP receives a release signing override.
        variant.signingConfig.setConfig(android.signingConfigs.getByName("debug"))
    }
}

// The standalone preview has its own Android app. Only build the plugin-free detail
// entrypoint here, using the engine revision of the SDK that compiles the Dart code.
if (flutterTrial) {
    val sdk = file(requireNotNull(System.getenv("FLUTTER_ROOT")) { "Set FLUTTER_ROOT for the M1 build" })
    val engine = sdk.resolve("bin/cache/engine.stamp").readText().trim()
    val flutter = sdk.resolve(if (System.getProperty("os.name").startsWith("Windows")) "bin/flutter.bat" else "bin/flutter")
    val dart = rootProject.file("flutter_task_detail")
    val arches = flutterArchitectures.values
    val abiArtifacts = flutterArchitectures.keys.map { it.replace('-', '_') }
    val packages = tasks.register<Exec>("flutterDetailPackages") {
        workingDir(dart)
        commandLine(flutter, "--no-version-check", "pub", "get")
        if (gradle.startParameter.isOffline) args("--offline")
    }
    val buildTypesByMode = mapOf(
        "debug" to listOf("debug"),
        "release" to listOf("release", "qa"),
    )
    for ((mode, buildTypes) in buildTypesByMode) {
        val capitalizedMode = mode.replaceFirstChar { it.uppercase() }
        val output = layout.buildDirectory.dir("flutterDetail/$mode").get().asFile
        val assemble = tasks.register<Exec>("compileFlutterDetail$capitalizedMode") {
            dependsOn(packages)
            workingDir(dart)
            val targets = if (mode == "debug") listOf("debug_android_application")
                else arches.map { "android_aot_bundle_release_$it" }
            commandLine(listOf(flutter, "assemble", "--no-version-check", "--output", output,
                "-dTargetFile=lib/main.dart", "-dTargetPlatform=android", "-dBuildMode=$mode",
                "-dAndroidArchs=${arches.joinToString(" ")}", "-dMinSdkVersion=26") + targets)
        }
        val bundle = tasks.register<Sync>("bundleFlutterDetail$capitalizedMode") {
            dependsOn(assemble)
            from(output) {
                include("flutter_assets/**")
                into("assets")
            }
            from(output) {
                include(flutterArchitectures.keys.map { "$it/app.so" })
                rename("app.so", "libapp.so")
                into("jni")
            }
            into(layout.buildDirectory.dir("flutterBundle/$mode"))
        }
        for (buildType in buildTypes) {
            val variant = buildType.replaceFirstChar { it.uppercase() }
            android.sourceSets[buildType].assets.srcDir(layout.buildDirectory.dir("flutterBundle/$mode/assets"))
            android.sourceSets[buildType].jniLibs.srcDir(layout.buildDirectory.dir("flutterBundle/$mode/jni"))
            tasks.matching { it.name == "pre${variant}Build" }.configureEach { dependsOn(bundle) }
            for (artifact in listOf("flutter_embedding") + abiArtifacts) {
                dependencies.add("${buildType}Implementation", "io.flutter:${artifact}_$mode:1.0.0-$engine")
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-common:1.9.4")
    implementation("androidx.media3:media3-exoplayer:1.9.4")
    implementation("androidx.media3:media3-exoplayer-hls:1.9.4")
    implementation("androidx.media3:media3-ui:1.9.4")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    implementation("ru.noties:jlatexmath-android:0.2.0")
    val cameraX = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("org.commonmark:commonmark:0.24.0")

    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
