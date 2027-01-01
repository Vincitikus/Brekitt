import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/** The key ScreenScraper gives to the app's developer, from a file that is never part of the project. Without it the app does not mention the site. */
val artProps = Properties().apply {
    val file = rootProject.file("screenscraper.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.vincitikus.brekitt"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    // Only for src/main/cpp/pads.cpp.
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.vincitikus.brekitt"
        minSdk = 26
        targetSdk = 37
        versionCode = 97
        versionName = "0.5.3"
        buildConfigField("String", "SCREENSCRAPER_ID", "\"${artProps.getProperty("id", "")}\"")
        buildConfigField("String", "SCREENSCRAPER_PASSWORD", "\"${artProps.getProperty("password", "")}\"")
        // The processors of phones, handhelds and Android TV boxes; the rar library is native code.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Robolectric fetches Android runtime jars; point it at Maven Central.
                it.systemProperty("robolectric.dependency.repo.url", "https://repo1.maven.org/maven2")
                it.systemProperty("robolectric.dependency.repo.id", "central")
                System.getenv("SCREENSHOT_DIR")?.let { dir -> it.environment("SCREENSHOT_DIR", dir) }
                it.maxHeapSize = "2g"
            }
        }
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

/**
 * Fails a release build that lost a picture. Console logos are looked up by name, so the resource shrinker can take
 * them for unused and empty them without a word. This reads the finished installer, where that shows.
 */
abstract class CheckPictures : DefaultTask() {
    @get:InputDirectory abstract val apks: DirectoryProperty
    @get:InputDirectory abstract val pictures: DirectoryProperty
    @get:Internal abstract val aapt2: RegularFileProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction fun check() {
        val expected = pictures.get().asFile.listFiles()!!.map { it.nameWithoutExtension }.toSet()
        val installers = apks.get().asFile.listFiles()!!.filter { it.extension == "apk" }
        check(installers.isNotEmpty()) { "There is no installer to check" }
        installers.forEach { apk ->
            val out = ByteArrayOutputStream()
            exec.exec { commandLine(aapt2.get().asFile.path, "dump", "resources", apk.path); standardOutput = out }
            val listed = Regex("""resource 0x\w+ drawable/(\w+).*\n\s+\([^)]*\) \(file\) (\S+)""").findAll(out.toString("UTF-8")).associate { it.groupValues[1] to it.groupValues[2] }
            ZipFile(apk).use { zip ->
                // What the shrinker leaves of a picture is one empty dot of under 100 bytes.
                val lost = expected.filter { name -> (listed[name]?.let { zip.getEntry(it)?.size } ?: 0) < 150 }
                check(lost.isEmpty()) { "${apk.name} lost ${lost.size} pictures: $lost. See res/raw/keep.xml." }
            }
            logger.lifecycle("${apk.name} holds all ${expected.size} pictures")
        }
    }
}

/** Builds the program behind Brekitt's own controllers, one for each kind of processor. It is a file the app carries, not a library it loads. */
abstract class BuildPads : DefaultTask() {
    @get:InputFile abstract val source: RegularFileProperty
    @get:Internal abstract val ndk: DirectoryProperty
    @get:Input abstract val ndkVersion: Property<String>
    @get:OutputDirectory abstract val out: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction fun build() {
        val host = ndk.get().dir("toolchains/llvm/prebuilt").asFile.listFiles()!!.first { it.isDirectory }
        val targets = mapOf("arm64-v8a" to "aarch64-linux-android30", "armeabi-v7a" to "armv7a-linux-androideabi30", "x86_64" to "x86_64-linux-android30")
        targets.forEach { (abi, target) ->
            val file = out.get().file("pads/$abi").asFile.apply { parentFile.mkdirs() }
            val clang = File(host, "bin/clang++").takeIf { it.exists() } ?: File(host, "bin/clang++.exe")
            exec.exec { commandLine(clang.path, "--target=$target", "-std=c++17", "-Os", "-Wall", "-Werror", "-fno-exceptions", "-fno-rtti", "-nostdlib++", "-s", "-Wl,-z,max-page-size=16384", source.get().asFile.path, "-o", file.path) }
        }
    }
}

androidComponents {
    onVariants { variant ->
        val pads = tasks.register<BuildPads>("build${variant.name.replaceFirstChar(Char::uppercase)}Pads") {
            source.set(layout.projectDirectory.file("src/main/cpp/pads.cpp"))
            ndk.set(sdkComponents.ndkDirectory)
            ndkVersion.set(android.ndkVersion)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(pads, BuildPads::out)
    }
    onVariants(selector().withBuildType("release")) { variant ->
        val check = tasks.register<CheckPictures>("checkReleasePictures") {
            apks.set(variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK))
            pictures.set(layout.projectDirectory.dir("src/main/res/drawable-nodpi"))
            aapt2.set(sdkComponents.aapt2.flatMap { it.executable })
        }
        afterEvaluate { tasks.named("assembleRelease") { finalizedBy(check) } }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Robolectric brings the same library for the computer, and the one for devices would be found first.
configurations.configureEach { if (name.endsWith("UnitTestRuntimeClasspath")) exclude(group = "org.conscrypt", module = "conscrypt-android") }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.work.runtime)
    // Unpacking: 7z in plain Java, rar through libarchive.
    implementation(libs.commons.compress)
    implementation(libs.xz)
    implementation(libs.libarchive)
    // Compressed Switch games. The tests run on a computer and need its build of the same library.
    implementation(variantOf(libs.zstd.jni) { artifactType("aar") })
    testImplementation(libs.zstd.jni)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.smbj)
    // The guided setup: pairs with Wireless Debugging. Bouncy Castle makes the certificate for it, and is the one the SMB library uses.
    implementation(libs.libadb) { exclude(group = "org.bouncycastle") }
    implementation(libs.conscrypt)
    implementation(libs.bouncycastle)
    implementation(libs.commons.net)
    implementation(libs.slf4j.nop)

    testImplementation(libs.junit)
    testImplementation(libs.coil.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.work.testing)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
