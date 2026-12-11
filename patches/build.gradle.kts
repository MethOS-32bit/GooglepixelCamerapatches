import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import com.android.tools.r8.utils.ArchiveResourceProvider
import ru.vyarus.gradle.plugin.animalsniffer.AnimalSniffer

plugins {
    // Fails the build if the patches file uses JDK APIs that do not exist on Android.
    alias(libs.plugins.animalsniffer)
}

group = "app.methos.pixelcamera"

patches {
    about {
        name = "Google Pixel Camera Patches"
        description = "Morphe patches for Google Pixel Camera"
        source = "git@github.com:MethOS-32bit/GooglepixelCamerapatches.git"
        author = "MethOS-32bit"
        contact = "na"
        website = "https://github.com/MethOS-32bit/GooglepixelCamerapatches"
        license = "GPLv3"
    }
}

// Separate configuration so gson is available at runtime for the
// generatePatchesList task but never bundled into the APK.
val patchListGeneratorClasspath = configurations.create("patchListGeneratorClasspath")

dependencies {
    compileOnly(libs.gson)
    patchListGeneratorClasspath(libs.gson)

    // Android API level 26 is the minimum API the patches are compiled for (see buildAndroid).
    signature(libs.android.api.signature) { artifact { type = "signature" } }
}

animalsniffer {
    // Checking only the compiled sources would miss bundled dependencies,
    // so the whole patches file is checked by checkAndroidApi below.
    sourceSets = emptyList()
}

// The extension is plain Java compiled against minimal Android API stubs (extension/stubs) and
// dexed with D8, so building it does not need an Android SDK. Morphe loads it with extendWith().
val extensionDir = rootProject.layout.projectDirectory.dir("extension")
val generatedExtensionResources = layout.buildDirectory.dir("generated/extensionResources")

val compileExtensionStubs = tasks.register<JavaCompile>("compileExtensionStubs") {
    source = fileTree(extensionDir.dir("stubs/src/main/java"))
    classpath = files()
    destinationDirectory.set(layout.buildDirectory.dir("extension/stubs"))
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val compileExtension = tasks.register<JavaCompile>("compileExtension") {
    source = fileTree(extensionDir.dir("src/main/java"))
    classpath = files(compileExtensionStubs.flatMap { it.destinationDirectory })
    destinationDirectory.set(layout.buildDirectory.dir("extension/classes"))
    // Java 8 bytecode: D8 runs with desugaring off (there is no android.jar here), so the classes
    // must not use Java 11 nest-based private access, which Android rejects with
    // IllegalAccessError. Java 8 makes javac generate access$ methods instead. No lambdas either.
    options.release.set(8)
    options.compilerArgs.add("-Xlint:-options")
}

val dexExtension = tasks.register("dexExtension") {
    val classesDir = compileExtension.flatMap { it.destinationDirectory }
    inputs.dir(classesDir)
    outputs.dir(generatedExtensionResources)

    doLast {
        val dexDir = temporaryDir.apply { deleteRecursively(); mkdirs() }
        val classFiles = classesDir.get().asFile.walk().filter { it.extension == "class" }.map { it.toPath() }.toList()
        D8.run(
            D8Command.builder()
                .addProgramFiles(classFiles)
                .setMode(CompilationMode.RELEASE)
                .setMinApiLevel(26)
                .setDisableDesugaring(true)
                .setOutput(dexDir.toPath(), OutputMode.DexIndexed)
                .build()
        )
        val target = generatedExtensionResources.get().file("extensions/pixelcamera.mpe").asFile
        target.parentFile.mkdirs()
        dexDir.resolve("classes.dex").copyTo(target, overwrite = true)
    }
}

sourceSets["main"].resources.srcDir(dexExtension)

tasks {
    val patchesFile = jar.flatMap { it.archiveFile }

    register<JavaExec>("generatePatchesList") {
        description = "Build patch with patch list"

        dependsOn(build)

        classpath = sourceSets["main"].runtimeClasspath + patchListGeneratorClasspath
        mainClass.set("util.PatchListGeneratorKt")
        argumentProviders.add(CommandLineArgumentProvider {
            listOf(patchesFile.get().asFile.absolutePath)
        })
    }

    // Runs D8 on every class in the patches file (the patches and all bundled dependencies)
    // but outputs class files instead of dex, so the check sees the code as it runs on Android,
    // after D8 has replaced methods it backports such as List.of() and Optional.isEmpty().
    val desugarPatchesClasses = register("desugarPatchesClasses") {
        val classpath = sourceSets["main"].compileClasspath
        val output = layout.buildDirectory.file("animalsniffer/patches-desugared.jar")

        inputs.file(patchesFile)
        inputs.files(classpath)
        outputs.file(output)

        doLast {
            val patchesPath = patchesFile.get().asFile.toPath()
            val outputPath = output.get().asFile.toPath()

            D8.run(
                D8Command.builder()
                    .addProgramResourceProvider(ArchiveResourceProvider.fromArchive(patchesPath, true))
                    .addClasspathFiles(classpath.files.filter { it.exists() }.map { it.toPath() })
                    .setMode(CompilationMode.DEBUG)
                    .setMinApiLevel(26)
                    .setOutput(outputPath, OutputMode.ClassFile)
                    .build()
            )
        }
    }

    val extractPatchesClasses = register<Sync>("extractPatchesClasses") {
        from(desugarPatchesClasses.map { zipTree(it.outputs.files.singleFile) }) {
            include("**/*.class")
        }
        into(layout.buildDirectory.dir("animalsniffer/patches-classes"))
    }

    val checkAndroidApi = register<AnimalSniffer>("checkAndroidApi") {
        description = "Checks that the patches file only uses APIs available on Android."
        group = "verification"

        source(extractPatchesClasses)
        classpath = sourceSets["main"].compileClasspath
        animalsnifferSignatures = configurations["signature"]
        animalsnifferClasspath = configurations["animalsniffer"]
        // Only used to show source lines in the report.
        sourcesDirs = sourceSets["main"].allSource.sourceDirectories
        reports.text.outputLocation = layout.buildDirectory.file("reports/animalsniffer/patches.text")
        reports.csv.outputLocation = layout.buildDirectory.file("reports/animalsniffer/patches.csv")
    }

    check {
        dependsOn(checkAndroidApi)
    }

    // buildAndroid does not depend on check.
    named("buildAndroid") {
        dependsOn(checkAndroidApi)
    }

    // Used by gradle-semantic-release-plugin.
    publish {
        dependsOn("generatePatchesList")
    }
}
