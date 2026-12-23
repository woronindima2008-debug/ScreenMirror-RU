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
        referenceImage.absolutePath, backgroundImage.absolutePath, output.absolutePath, "receiver")
}

android {
    namespace = "ru.screenmirror.receiver"
    compileSdk = 35
    defaultConfig { applicationId = "ru.screenmirror.receiver"; minSdk = 26; targetSdk = 35; versionCode = 2; versionName = "0.2.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    sourceSets.getByName("main").res.srcDir(cosmicReferenceRes)
}

tasks.named("preBuild").configure { dependsOn(generateCosmicReferenceArt) }

dependencies {
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("org.java-websocket:Java-WebSocket:1.5.7")
    implementation("com.google.zxing:core:3.5.3")
}
