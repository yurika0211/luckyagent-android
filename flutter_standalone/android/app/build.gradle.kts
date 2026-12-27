plugins {
    id("com.android.application")
    id("dev.flutter.flutter-gradle-plugin")
}

val legacyUpgradeFixture = providers.gradleProperty("luckyagentLegacyUpgradeFixture").orNull == "true"

android {
    namespace = "com.luckyagent.luckyagent_standalone"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = if (legacyUpgradeFixture) "com.luckyagent.migrationfixture" else "com.luckyagent.luckyagent_standalone"
        minSdk = flutter.minSdkVersion
        targetSdk = 36
        versionCode = if (legacyUpgradeFixture) 2 else flutter.versionCode
        versionName = flutter.versionName
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.google.zxing:core:3.5.3")
}

flutter {
    source = "../.."
}
