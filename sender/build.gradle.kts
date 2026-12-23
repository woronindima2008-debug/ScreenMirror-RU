import javax.imageio.ImageIO
import java.io.File

plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

val cosmicReferenceRes = layout.buildDirectory.dir("generated/res/cosmicReference")
val generateCosmicReferenceArt by tasks.registering {
    val referenceImage = rootProject.file("assets/menu_reference.png")
    inputs.file(referenceImage)
    outputs.dir(cosmicReferenceRes)
    doLast {
        check(referenceImage.isFile) { "Approved menu reference image is missing: ${referenceImage.path}" }
        val source = ImageIO.read(referenceImage) ?: error("Cannot decode approved menu reference image")
        val output = cosmicReferenceRes.get().dir("drawable-nodpi").asFile
        output.mkdirs()
        fun crop(name: String, x: Int, y: Int, width: Int, height: Int) {
            require(x >= 0 && y >= 0 && x + width <= source.width && y + height <= source.height) {
                "Crop for $name is outside approved reference image (${source.width}x${source.height})"
            }
            check(ImageIO.write(source.getSubimage(x, y, width, height), "png", File(output, name))) {
                "PNG writer unavailable for $name"
            }
        }
        // Exact photo-only sample labelled "Фон (главное меню)" in the approved mockup.
        crop("cosmic_photo_background.png", 20, 434, 430, 268)
        // Exact connection-background sample from the approved mockup.
        crop("connection_photo_background.png", 20, 756, 430, 248)
        // Photo crop from the app-icon sample, excluding its small wordmark.
        crop("launcher_icon_art.png", 96, 66, 190, 190)
    }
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
}
