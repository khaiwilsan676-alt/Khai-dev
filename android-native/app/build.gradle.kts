plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
    id("com.google.protobuf")
}
android {
    namespace = "com.hurry.voicechat"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.zyora.app"
        // Google Play automatic protection requires Android 7.0 (API 24) or newer.
        minSdk = 24
        targetSdk = 36
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = System.getenv("HURRY_VERSION_NAME") ?: "1.0"

        // The Google Services plugin normally generates this resource from
        // google-services.json. Some Firebase downloads omit OAuth clients,
        // which otherwise makes NativeLoginScreen fail Kotlin compilation.
        val googleServicesFile = file("google-services.json")
        val hasWebOAuthClient = if (googleServicesFile.exists()) {
            runCatching {
                val config = groovy.json.JsonSlurper().parse(googleServicesFile) as Map<*, *>
                val clients = config["client"] as? List<*> ?: emptyList<Any>()
                clients.any { client ->
                    val clientMap = client as? Map<*, *> ?: emptyMap<Any, Any>()
                    val oauthClients = clientMap["oauth_client"] as? List<*> ?: emptyList<Any>()
                    oauthClients.any { oauth ->
                        val oauthMap = oauth as? Map<*, *> ?: emptyMap<Any, Any>()
                        oauthMap["client_type"].toString() == "3"
                    }
                }
            }.getOrDefault(false)
        } else false
        if (!hasWebOAuthClient) {
            resValue(
                "string",
                "default_web_client_id",
                System.getenv("GOOGLE_WEB_CLIENT_ID") ?: ""
            )
        }
    }
    // Keep the existing debug signing unchanged. Release signing is supplied
    // only by GitHub Actions secrets; never commit a keystore or passwords.
    signingConfigs {
        getByName("debug") {
            storeFile = file("${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            val releaseStorePath = System.getenv("RELEASE_STORE_FILE")
            if (!releaseStorePath.isNullOrBlank()) {
                storeFile = file(releaseStorePath)
                storePassword = System.getenv("RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            // Enable R8 for release AAB size/code optimization. App-owned classes
            // remain protected by proguard-rules.pro to avoid reflection/serialization regressions.
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Keep resource shrinking disabled for this pass to avoid removing
            // resources referenced dynamically by the app or native integrations.
            // Include native symbol tables so Play Console can symbolicate native crashes.
            ndk {
                debugSymbolLevel = "FULL"
            }
            // Prefer the separately configured upload key when present. Until
            // the owner supplies one, use the stable CI debug keystore only as
            // a temporary signing key for Release-variant testing.
            signingConfig = if (System.getenv("RELEASE_STORE_FILE").isNullOrBlank()) {
                signingConfigs.getByName("debug")
            } else {
                signingConfigs.getByName("release")
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The native onboarding screen uses the original gender illustrations stored in
// the web app's public directory. Copy them into generated Android resources
// with Android-safe lowercase resource names before resource processing.
val generatedGenderResources = layout.buildDirectory.dir("generated/res/genderAssets")
val copyGenderAssets = tasks.register<Copy>("copyGenderAssets") {
    // APK and AAB tasks share this generated resource directory. Rebuild it from
    // source assets each time so previously converted WebP files cannot be
    // copied alongside freshly converted files as duplicate Android resources.
    doFirst {
        generatedGenderResources.get().asFile.deleteRecursively()
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(rootProject.layout.projectDirectory.dir("../public")) {
        include(
            "file_0000000080788211ba5618b5a485efa2.png", "logo.png", "IMG_20261031_121547.png", "IMG_20261031_121627.png",
            "1796221810833.png", "IMG_20260912_144404.png", "IMG_20260912_144324.png",
            "IMG_20260912_144347.png", "file_00000000048882118276c7215012963f.png",
            "file_0000000076748211956d089fccef8b2d.png", "file_00000000e44c8211a42bb300082ad413.png",
            "file_0000000033348246b73ea85588488c24.png", "IMG_20260916_002115.png",
            "file_000000009aac81faa8564416680aba4e.png",
            "IMG_20260804_211013.jpg", "IMG_20260804_211031.jpg",
            "IMG_20260822_143032.png", "1787389350745~2.jpg", "IMG_20260822_143348.png",
            "IMG_20260822_143408.png", "IMG_20260822_143422~2.jpg",
            "IMG_20260822_011134.png", "IMG_20260822_011118.png", "IMG_20260822_011103.png",
            "IMG_20260822_011041.png", "IMG_20260822_011151.png", "IMG_20260822_011205.png",
            "IMG_20260822_011218.png", "IMG_20260822_011028.png", "1787337855180~2.jpg",
            "IMG_20260822_011000.png", "file_00000000993c8208ae462545f9ccb0ba.png",
            "file_00000000330c8211b80be136b631b3e0.png", "file_000000009d808211b8ffb7c2183b4ef5.png",
            "1787344138649~2.jpg", "file_00000000e56882119c217d508b6733dc.png",
            "IMG_20260913_000423.png", "IMG_20260912_235156.png", "IMG_20260912_235215.png",
            "IMG_20260912_235230.png",
            "IMG_20260908_192143.png", "IMG_20260908_192120.png",
            "IMG_20260908_192203.png", "IMG_20260908_192013.png",
            "IMG_20260908_192050.png", "IMG_20260908_191941.png",
            "IMG_20260908_191906.png", "IMG_20260908_191930.png",
            "IMG_20260910_114515.png", "IMG_20260910_114613.png",
            "IMG_20260910_114625.png", "file_00000000d0ec820ba666eab8bea30204.png",
            "file_000000000f0c820b95490c9d927692d9.png",
            "file_0000000023cc8230baec62632d74e698.png",
            "file_00000000d9b08211b0304c61b802348b.png",
            "file_000000003d24821182882f8ca412d2b6.png",
            "1787413631876~2.jpg", "file_00000000ced481fa9117afc4fa91791e.png",
            "file_00000000eb0081f4885ade7d7db3bef8.png", "fruit-party-logo.jpg", "file_000000009d808211b8ffb7c2183b4ef5.png", "file_00000000c9e08211ab3e8c4d511b7965.png", "file_000000009d808211b8ffb7c2183b4ef5.png", "file_00000000c9e08211ab3e8c4d511b7965.png", "file_000000005f948210bbb51c62a68f797a.png",
            "IMG_20260915_225333.png", "IMG_20260915_225426.png", "IMG_20260915_225404.png",
            "IMG_20260915_225349.png", "IMG_20260915_225447.png", "IMG_20260915_225506.png",
            "IMG_20260915_225536.png", "IMG_20261101_125212.png",
            "file_00000000f26c81f88083bc494a0f229b.png", "file_00000000fe848207abf557a118ff8a5b.png",
            "file_00000000a25081fbb57574619596eed8.png", "IMG_20261022_212625.png", "IMG_20261028_004355.png"
        )
        rename { fileName ->
            when {
                fileName == "file_0000000080788211ba5618b5a485efa2.png" -> "zyora_splash_only.png"
                fileName == "1796221810833.png" -> "login_background.png"
                fileName == "IMG_20260912_144404.png" -> "honour_bg.png"
                fileName == "IMG_20260912_144324.png" -> "charm_bg.png"
                fileName == "IMG_20260912_144347.png" -> "room_bg.png"
                fileName == "file_00000000048882118276c7215012963f.png" -> "home_card_frame.png"
                fileName == "file_0000000076748211956d089fccef8b2d.png" -> "home_banner_one.png"
                fileName == "file_00000000e44c8211a42bb300082ad413.png" -> "home_banner_two.png"
                fileName == "file_0000000033348246b73ea85588488c24.png" -> "home_banner_three.png"
                fileName == "IMG_20260916_002115.png" -> "home_checkin_decoration.png"
                fileName == "file_000000009aac81faa8564416680aba4e.png" -> "home_house_icon.png"
                fileName == "logo.png" -> "zyora_logo.png"
                fileName in setOf("IMG_20260908_192143.png", "IMG_20260908_192120.png", "IMG_20260908_192203.png", "IMG_20260908_192013.png", "IMG_20260908_192050.png", "IMG_20260908_191941.png", "IMG_20260908_191906.png", "IMG_20260908_191930.png", "IMG_20260910_114515.png", "IMG_20260910_114613.png", "IMG_20260910_114625.png", "file_00000000d0ec820ba666eab8bea30204.png", "file_000000000f0c820b95490c9d927692d9.png", "file_0000000023cc8230baec62632d74e698.png", "file_00000000d9b08211b0304c61b802348b.png", "file_000000003d24821182882f8ca412d2b6.png", "1787413631876~2.jpg", "file_00000000ced481fa9117afc4fa91791e.png", "file_00000000eb0081f4885ade7d7db3bef8.png", "fruit-party-logo.jpg", "file_000000009d808211b8ffb7c2183b4ef5.png", "file_00000000c9e08211ab3e8c4d511b7965.png", "file_000000005f948210bbb51c62a68f797a.png") -> "fp_" + fileName.lowercase().replace("~", "_").replace("-", "_").replace(" ", "_")
                fileName.startsWith("IMG_20261031") || fileName.startsWith("IMG_20260804") -> fileName.lowercase()
                else -> "wp_" + fileName.lowercase().replace("~", "_").replace("-", "_").replace(" ", "_")
            }
        }
    }
    into(generatedGenderResources.map { it.dir("drawable") })
}

android.sourceSets.getByName("main").res.srcDir(generatedGenderResources)

// WebP conversion is an optional size optimization, not a build requirement.
// Android natively packages PNG/JPG drawables, so keep originals when cwebp is
// unavailable rather than failing the APK build on a missing host executable.
val optimizeGeneratedArtwork = tasks.register("optimizeGeneratedArtwork") {
    dependsOn(copyGenderAssets)
    doLast {
        val cwebpAvailable = try {
            val probe = ProcessBuilder("cwebp", "-version")
                .redirectErrorStream(true)
                .start()
            probe.inputStream.close()
            probe.waitFor() == 0
        } catch (_: Exception) {
            false
        }
        if (!cwebpAvailable) {
            logger.lifecycle("cwebp not installed; keeping original PNG/JPG artwork.")
            return@doLast
        }

        val drawableDir = generatedGenderResources.get().dir("drawable").asFile
        drawableDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in setOf("png", "jpg", "jpeg") }
            .forEach { source ->
                val webp = source.resolveSibling(source.nameWithoutExtension + ".webp")
                exec {
                    commandLine("cwebp", "-quiet", "-q", "82", source.absolutePath, "-o", webp.absolutePath)
                }
                source.delete()
            }
    }
}
tasks.named("preBuild").configure {
    dependsOn(optimizeGeneratedArtwork)
}

kotlin {
    jvmToolchain(17)
}
protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:4.29.3"
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                // Register the Java builtin explicitly for every Android variant,
                // including androidTest. It is not pre-created by the Android plugin.
                create("java") {
                    option("lite")
                }
            }
        }
    }
}

dependencies {
    implementation("com.android.billingclient:billing:8.0.0")
    implementation("com.google.protobuf:protobuf-javalite:4.29.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(platform("com.google.firebase:firebase-bom:34.4.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.android.gms:play-services-tasks:18.3.2")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation(platform("androidx.compose:compose-bom:2025.09.00"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-datasource:1.8.0")
    implementation("androidx.media3:media3-database:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    implementation("androidx.navigation:navigation-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt.coil3:coil:3.3.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    // Coil does not animate GIFs unless its GIF decoder is explicitly installed.
    implementation("io.coil-kt.coil3:coil-gif:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("io.socket:socket.io-client:2.1.1")
    implementation("io.agora.rtc:voice-sdk:4.7.1")
    implementation("androidx.room:room-runtime:2.8.4")
    implementation("androidx.room:room-ktx:2.8.4")
    ksp("androidx.room:room-compiler:2.8.4")
}
