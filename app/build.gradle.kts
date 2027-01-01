import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.konan.properties.Properties
import java.io.FileInputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.detekt)
}

val keystorePropertiesFile: File = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

fun hasSigningVars(): Boolean {
    return providers.environmentVariable("SIGNING_KEY_ALIAS").orNull != null
            && providers.environmentVariable("SIGNING_KEY_PASSWORD").orNull != null
            && providers.environmentVariable("SIGNING_STORE_FILE").orNull != null
            && providers.environmentVariable("SIGNING_STORE_PASSWORD").orNull != null
}

// providers.exec rather than ProcessBuilder, so the configuration cache accepts it. A tree without a
// local `main` gets an empty pin instead of a failed build.
val repoRootDir: File = rootProject.projectDir
fun gitOutput(vararg command: String): String = try {
    providers.exec {
        commandLine(*command)
        workingDir = repoRootDir
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
} catch (e: Exception) {
    logger.warn("Git command [${command.joinToString(" ")}] failed [$e]")
    ""
}

// The pin: the upstream commit our work sits on (the merge-base with the mirror branch, not our own
// HEAD) and its committer date in UTC. Upstream's version name stands still for months; this does not.
val upstreamBaseSha = gitOutput("git", "merge-base", "HEAD", "main").take(8)
val upstreamBaseStamp = gitOutput("git", "show", "-s", "--format=%ct", upstreamBaseSha.ifEmpty { "main" })
    .toLongOrNull()
    ?.let { Instant.ofEpochSecond(it).atZone(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd.HH-mm")) }
val upstreamPin = when {
    upstreamBaseSha.length != 8 -> ""
    upstreamBaseStamp != null -> "+$upstreamBaseStamp.g$upstreamBaseSha"
    else -> "+g$upstreamBaseSha"
}

// The build counter is always written zero-padded to three digits (+001, +050), so that file lists
// sort in build order. It starts again at +000 on every new upstream base.
// Everything named after a build — versionName, archivesName, the buildFoss APK, and the release tag
// derived from it — comes from this one string, so they can never disagree.
val isNewBase = upstreamBaseSha.length == 8 && upstreamBaseSha != project.property("BUILD_BASE").toString()
val forkBuildNumber = if (isNewBase) 0 else project.property("BUILD_NUMBER").toString().toInt()
val forkVersionName = "${project.property("VERSION_NAME")}$upstreamPin+${"%03d".format(forkBuildNumber)}"

// A plain number, one higher with every build, never reset and computed from nothing.
val forkVersionCode = project.property("FORK_VERSION_CODE").toString().toInt()

base {
    archivesName = "shiroikuma-denwa_${forkVersionName}_arm64-v8a"
}

android {
    compileSdk = project.libs.versions.app.build.compileSDKVersion.get().toInt()

    defaultConfig {
        applicationId = project.property("APP_ID").toString()
        minSdk = project.libs.versions.app.build.minimumSDK.get().toInt()
        targetSdk = project.libs.versions.app.build.targetSDK.get().toInt()
        versionName = forkVersionName
        versionCode = forkVersionCode
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            register("release") {
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
            }
        } else if (hasSigningVars()) {
            register("release") {
                keyAlias = providers.environmentVariable("SIGNING_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("SIGNING_KEY_PASSWORD").get()
                storeFile = file(providers.environmentVariable("SIGNING_STORE_FILE").get())
                storePassword = providers.environmentVariable("SIGNING_STORE_PASSWORD").get()
            }
        } else {
            logger.warn("Warning: No signing config found. Build will be unsigned.")
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (keystorePropertiesFile.exists() || hasSigningVars()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    flavorDimensions.add("variants")
    productFlavors {
        register("foss")
        register("gplay")
    }

    sourceSets {
        getByName("main").java.directories.add("src/main/kotlin")
    }

    compileOptions {
        val currentJavaVersionFromLibs =
            JavaVersion.valueOf(libs.versions.app.build.javaVersion.get())
        sourceCompatibility = currentJavaVersionFromLibs
        targetCompatibility = currentJavaVersionFromLibs
    }

    dependenciesInfo {
        includeInApk = false
    }

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }

    tasks.withType<KotlinCompile> {
        compilerOptions.jvmTarget.set(
            JvmTarget.fromTarget(project.libs.versions.app.build.kotlinJVMTarget.get())
        )
    }

    namespace = project.property("APP_NAMESPACE").toString()

    lint {
        checkReleaseBuilds = false
        abortOnError = true
        warningsAsErrors = false
        baseline = file("lint-baseline.xml")
        lintConfig = rootProject.file("lint.xml")
    }

    bundle {
        language {
            enableSplit = false
        }
    }
}

detekt {
    baseline = file("detekt-baseline.xml")
    config.setFrom("$rootDir/detekt.yml")
    buildUponDefaultConfig = true
    allRules = false
}

tasks.register("buildFoss") {
    description = "Build the foss release APK, copy it to ~/tmp and raise the build numbers"
    dependsOn("assembleFossRelease")
    doLast {
        val apkName = "shiroikuma-denwa_${forkVersionName}_arm64-v8a.apk"
        val outputDir = layout.buildDirectory.dir("outputs/apk/foss/release").get().asFile
        val targetFile = File(File(System.getProperty("user.home"), "tmp"), apkName)
        // By name, not the first one found: an older APK may still lie in the output directory.
        val apk = outputDir.listFiles { _, name -> name.endsWith(".apk") && name.contains("_${forkVersionName}_") }
            ?.singleOrNull()
            ?: throw GradleException("No single APK of $forkVersionName in $outputDir")
        if (targetFile.exists()) throw GradleException("$targetFile exists; a build never overwrites another")
        apk.copyTo(targetFile)
        println("\u001b[1;36m>>> ~/tmp/$apkName\u001b[0m")

        val propsFile = rootProject.file("gradle.properties")
        val raised = mapOf(
            "BUILD_NUMBER" to (forkBuildNumber + 1).toString(),
            "BUILD_BASE" to upstreamBaseSha.ifEmpty { project.property("BUILD_BASE").toString() },
            "FORK_VERSION_CODE" to (forkVersionCode + 1).toString(),
        )
        propsFile.writeText(raised.entries.fold(propsFile.readText()) { text, (key, value) ->
            text.replace(Regex("(?m)^$key=.*$"), "$key=$value")
        })
        println("\u001b[1;36m>>> next build: $raised\u001b[0m")
    }
}

dependencies {
    implementation(libs.fossify.commons)
    implementation(libs.androidx.documentfile)
    implementation(libs.compose.activity)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.material3)
    implementation(libs.indicator.fast.scroll)
    implementation(libs.autofit.text.view)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.eventbus)
    implementation(libs.libphonenumber)
    implementation(libs.geocoder)
    detektPlugins(libs.compose.detekt)
}
