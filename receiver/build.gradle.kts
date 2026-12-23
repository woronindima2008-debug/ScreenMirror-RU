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
        // Astronaut photo crop used by the wide Android TV launcher banner.
        crop("tv_banner_art.png", 96, 66, 190, 190)
        val bannerBackground = java.awt.image.BufferedImage(320, 180, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val bgGraphics = bannerBackground.createGraphics()
        bgGraphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        bgGraphics.drawImage(source.getSubimage(20, 447, 430, 242), 0, 0, 320, 180, null)
        bgGraphics.dispose()
        check(ImageIO.write(bannerBackground, "png", File(output, "tv_banner_background.png"))) {
            "PNG writer unavailable for TV banner background"
        }
        // Render crisp, frost-topped lettering for the wide TV launcher tile.
        val wordmark = java.awt.image.BufferedImage(320, 180, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g = wordmark.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val fontTop = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD or java.awt.Font.ITALIC, 29)
        val fontBottom = java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.BOLD or java.awt.Font.ITALIC, 24)
        g.font = fontTop
        g.color = java.awt.Color(56, 200, 255, 105)
        g.drawString("Dmitry", 134, 84)
        g.paint = java.awt.GradientPaint(132f, 56f, java.awt.Color(255,255,255), 220f, 86f, java.awt.Color(105,220,255))
        g.drawString("Dmitry", 132, 82)
        g.font = fontBottom
        g.color = java.awt.Color(56, 200, 255, 105)
        g.drawString("Translation", 134, 119)
        g.paint = java.awt.GradientPaint(132f, 91f, java.awt.Color(245,252,255), 270f, 120f, java.awt.Color(56,200,255))
        g.drawString("Translation", 132, 117)
        g.paint = null
        g.color = java.awt.Color(245, 253, 255, 220)
        g.stroke = java.awt.BasicStroke(1.4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
        for (x in 134..292 step 9) {
            g.drawLine(x, 58, x + 3, 55)
            g.drawLine(x + 2, 94, x + 5, 91)
        }
        g.dispose()
        check(ImageIO.write(wordmark, "png", File(output, "tv_banner_wordmark_art.png"))) {
            "PNG writer unavailable for TV wordmark"
        }

    }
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
