import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.library)
}

// The Tailscale node: Go code (golib/tunnel) bound with gomobile into an AAR
// that holds the Java classes and the native library of each CPU architecture.
// Only the Android build asks for it, so desktop tests and the iOS compile
// need no Go. The AAR is unpacked because a library module cannot depend on an
// .aar file: its classes go on the compile classpath, its .so files into the
// jniLibs of the build.
val tunnelAar = layout.buildDirectory.file("tunnel/tunnel.aar")
val tunnelUnpacked = layout.buildDirectory.dir("tunnel/unpacked")

val buildTunnelLibrary = tasks.register<Exec>("buildTunnelLibrary") {
    description = "Builds the Tailscale node with gomobile (needs Go and the NDK, see mise.toml)."
    val script = rootProject.file("scripts/build-tunnel.sh")
    inputs.files(fileTree(rootProject.file("golib")) { include("**/*.go", "go.mod", "go.sum") })
    inputs.file(script)
    outputs.file(tunnelAar)
    commandLine(script.absolutePath, tunnelAar.get().asFile.absolutePath)
}

val unpackTunnelLibrary = tasks.register<Sync>("unpackTunnelLibrary") {
    from(zipTree(tunnelAar)) {
        include("classes.jar", "jni/**")
    }
    into(tunnelUnpacked)
    dependsOn(buildTunnelLibrary)
}

// AGP does not see that the jniLibs folder is made by a task.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(unpackTunnelLibrary)
}

val tunnelClasses =files(tunnelUnpacked.map { it.file("classes.jar") }).builtBy(unpackTunnelLibrary)

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }
    // Desktop exists to run the shared logic and render the shared screens
    // in tests, without a device.
    jvm("desktop") {
        compilerOptions {
            jvmTarget = JvmTarget.JVM_17
        }
    }
    // One static framework, Shared, for the Swift host app in iosApp. Linking
    // it needs a Mac: under Linux these targets only compile, and the
    // ios-framework workflow builds the XCFramework on a macOS runner.
    val xcframework = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            xcframework.add(this)
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":transport"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(libs.serialization.json)
            implementation(libs.lifecycle.viewmodel.compose)
            api(libs.koin.core)
            implementation(libs.koin.compose.viewmodel)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.coroutines.android)
            // The Tailscale node (golib/tunnel). Only Android compiles against it.
            implementation(tunnelClasses)
        }
        val desktopTest by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.koin.test)
            }
        }
    }
}

android {
    namespace = "io.github.c4software.gliff.shared"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    sourceSets.getByName("main").jniLibs.srcDir(files(tunnelUnpacked.map { it.dir("jni") }).builtBy(unpackTunnelLibrary))

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
