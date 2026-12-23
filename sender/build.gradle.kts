plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

val cosmicReferenceRes = layout.buildDirectory.dir("generated/res/cosmicReference")
val generateCosmicReferenceArt by tasks.registering(Exec::class) {
    val referenceImage = rootProject.file("assets/menu_reference.png")
    val backgroundImage = rootProject.file("assets/99px_ru_wallpaper_346478_kosmonavt_v_kosmose_v_oblakah.jpg")
    val output = cosmicReferenceRes.get().dir("drawable-nodpi").asFile
    inputs.file(referenceImage)
    inputs.file(backgroundImage)
    outputs.dir(cosmicReferenceRes)
    doFirst { output.mkdirs() }
    commandLine("python3", rootProject.file("scripts/generate_cosmic_reference_art.py").absolutePath,
        referenceImage.absolutePath, backgroundImage.absolutePath, output.absolutePath, "sender")
}

android {
    namespace = "ru.screenmirror.sender"
    compileSdk = 35
    defaultConfig { applicationId = "ru.screenmirror.sender"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "0.2.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    sourceSets.getByName("main").res.srcDir(cosmicReferenceRes)
}

tasks.named("preBuild").configure { dependsOn(generateCosmicReferenceArt) }

dependencies {
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    // JourneyApps CaptureManager calls AndroidX ContextCompat at runtime.
    implementation("androidx.core:core:1.15.0")
}
