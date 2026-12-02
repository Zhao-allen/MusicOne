import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.util.Properties

plugins {
    id("com.android.application") version "9.2.1"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
}

val sourceProperties = Properties().apply {
    rootProject.file("source.properties").reader(Charsets.UTF_8).use { load(it) }
}
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
val sourceId = sourceProperties.getProperty("sourceId")
val sourceName = sourceProperties.getProperty("sourceName")
val packageVersion = providers.gradleProperty("sourceVersion").map(String::toInt)
    .getOrElse(sourceProperties.getProperty("sourceVersion").toInt())
val packageVersionName = sourceProperties.getProperty("sourceVersionName") + ".$packageVersion"

abstract class GenerateSourceManifest : DefaultTask() {
    @get:Input abstract val manifestJson: Property<String>
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @TaskAction fun generate() {
        outputDirectory.get().asFile.apply { mkdirs() }
            .resolve("musicone-source.json").writeText(manifestJson.get(), Charsets.UTF_8)
    }
}
val generateSourceManifest = tasks.register<GenerateSourceManifest>("generateSourceManifest") {
    manifestJson.set(
        """{"id":${quoted(sourceId)},"name":${quoted(sourceName)},"kind":"SUPPLEMENTAL","versionCode":$packageVersion,"versionName":${quoted(packageVersionName)},"entryClass":"org.musicone.migu.MiguSupplementalSource","apiVersion":1,"minHostVersionCode":5,"minHostVersionName":"0.3.1-过桥米线","minAndroid":23,"kotlinVersion":"2.3.21","composeVersion":"1.11.4","capabilities":["SEARCH","PLAYBACK"],"useCustomPages":false}"""
    )
    outputDirectory.set(layout.buildDirectory.dir("generated/source-manifest/assets"))
}

android {
    namespace = "org.musicone.migu"
    compileSdk = 37
    androidResources { additionalParameters += listOf("--package-id", "0x76", "--allow-reserved-package-id") }
    defaultConfig {
        applicationId = "org.musicone.supplemental.migu"
        minSdk = 23
        targetSdk = 37
        versionCode = packageVersion
        versionName = packageVersionName
        buildConfigField("String", "SOURCE_ID", quoted(sourceId))
        buildConfigField("String", "SOURCE_NAME", quoted(sourceName))
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    signingConfigs.getByName("debug") { enableV1Signing = true; enableV2Signing = true }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "source-rules.pro")
        }
    }
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(generateSourceManifest, GenerateSourceManifest::outputDirectory)
}

dependencies {
    compileOnly("org.jetbrains.kotlin:kotlin-stdlib:2.3.21")
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    compileOnly(files(providers.gradleProperty("sourceSdk")
        .getOrElse("../../source-sdk/build/outputs/aar/source-sdk-release.aar")))
    compileOnly("androidx.compose.runtime:runtime:1.11.4")
    compileOnly("androidx.compose.ui:ui:1.11.4")
    compileOnly("androidx.compose.foundation:foundation:1.11.4")
    compileOnly("androidx.compose.material3:material3:1.4.0")
}

tasks.register("packageMscp") {
    dependsOn("assembleRelease")
    doLast {
        val releaseDir = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val candidates = releaseDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("apk", ignoreCase = true) }
            .orEmpty()
        check(candidates.size == 1) {
            "Expected exactly one release APK in $releaseDir, found: ${candidates.map { it.name }}"
        }
        val output = layout.buildDirectory.file("outputs/migu-supplemental.mscp").get().asFile
        output.parentFile.mkdirs()
        candidates.single().copyTo(output, overwrite = true)
        logger.lifecycle("MSCP package created: ${output.absolutePath}")
    }
}
