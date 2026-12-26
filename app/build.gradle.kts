plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.alex.storyshelf"
    compileSdk = 36
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "com.alex.storyshelf.carnival"
        minSdk = 26
        testInstrumentationRunner = "com.alex.storyshelf.AccessibilitySmoke"
        targetSdk = 36
        versionCode = 3
        versionName = "0.1.2"
        ndk { abiFilters += "arm64-v8a" }
    }
    val debugStore = providers.environmentVariable("STORYSHELF_DEBUG_KEYSTORE").orNull?.let { file(it) }
        ?: rootProject.file(".signing/storyshelf-development.p12")
    signingConfigs.getByName("debug") {
        if (debugStore.isFile) {
            storeFile = debugStore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    defaultConfig { buildConfigField("String", "NARRATOR_LABEL", "\"ZipVoice · offline\"") }
    buildFeatures { compose = true; buildConfig = true }
    sourceSets.getByName("test").java.srcDir(rootProject.file("tests"))
}
dependencies {
    implementation("org.jsoup:jsoup:1.19.1")
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.tooling.preview)
    implementation(libs.activity.compose)
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.compose.foundation:foundation")
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    debugImplementation(libs.compose.tooling)
    testImplementation(libs.junit)
    testImplementation("org.robolectric:robolectric:4.16.1")
}

// Provision pinned native/model assets at build time only when a checkout lacks them.
val stageVoiceAssets by tasks.registering(Exec::class) {
    workingDir(rootProject.projectDir)
    commandLine("python3", "scripts/stage-assets.py")
    onlyIf {
        !file("src/main/assets/voice/decoder.int8.onnx.parts/part-00").isFile ||
        !file("src/main/jniLibs/arm64-v8a/libsherpa-onnx-jni.so").isFile
    }
}
tasks.named("preBuild") { dependsOn(stageVoiceAssets) }
