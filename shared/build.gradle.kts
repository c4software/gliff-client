import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

// The Tailscale node: Go code (golib/tunnel) bound with gomobile into an AAR
// that holds the Java classes and the native library of each CPU architecture.
// Only the Android build asks for it, so desktop tests and the iOS compile
// need no Go. The AAR is unpacked because a library module cannot depend on an
// .aar file: its classes go on the compile classpath, its .so files into the
// jniLibs of the build.
val tunnelAar = layout.buildDirectory.file("tunnel/tunnel.aar")
val tunnelClassesJar = layout.buildDirectory.file("tunnel/classes.jar")

val buildTunnelLibrary = tasks.register<Exec>("buildTunnelLibrary") {
    description = "Builds the Tailscale node with gomobile (needs Go and the NDK, see mise.toml)."
    val script = rootProject.file("scripts/build-tunnel.sh")
    inputs.files(fileTree(rootProject.file("golib")) { include("**/*.go", "go.mod", "go.sum") })
    inputs.file(script)
    outputs.file(tunnelAar)
    commandLine(script.absolutePath, tunnelAar.get().asFile.absolutePath)
}

// Splits the AAR: classes.jar to a fixed place, the native libraries to the
// folder AGP chooses for them (see addGeneratedSourceDirectory below).
abstract class UnpackTunnelLibrary @Inject constructor(
    private val files: FileSystemOperations,
    private val archives: ArchiveOperations,
) : DefaultTask() {
    @get:InputFile
    abstract val aar: RegularFileProperty

    @get:OutputFile
    abstract val classesJar: RegularFileProperty

    @get:OutputDirectory
    abstract val jniLibs: DirectoryProperty

    @TaskAction
    fun unpack() {
        files.copy {
            from(archives.zipTree(aar)) { include("classes.jar") }
            into(classesJar.get().asFile.parentFile)
        }
        files.sync {
            from(archives.zipTree(aar)) {
                include("jni/**")
                // jni/<abi>/libgojni.so becomes <abi>/libgojni.so.
                eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray()) }
                includeEmptyDirs = false
            }
            into(jniLibs)
        }
    }
}

val unpackTunnelLibrary = tasks.register<UnpackTunnelLibrary>("unpackTunnelLibrary") {
    aar = tunnelAar
    classesJar = tunnelClassesJar
    dependsOn(buildTunnelLibrary)
}

val tunnelClasses = files(tunnelClassesJar).builtBy(unpackTunnelLibrary)

kotlin {
    android {
        namespace = "io.github.c4software.gliff.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 29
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
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            xcframework.add(this)
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":transport"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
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
                implementation(libs.koin.test)
            }
        }
    }
}

// The native files go into every variant through the variant API; AGP orders
// the unpack task before the merge of the jniLibs folders.
androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(unpackTunnelLibrary, UnpackTunnelLibrary::jniLibs)
    }
}
