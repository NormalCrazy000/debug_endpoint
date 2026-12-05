// Manual end-to-end test kit: a ZeroMQ PUB that encodes with codecs generated from schemas/
plugins {
    application
}

val sbeVersion = "1.42.1"
val protobufVersion = "4.36.2"

repositories {
    mavenCentral()
}

// Agrona 2.x (used by sbe-tool and the generated SBE codecs) needs this export on Java 17
val agronaJvmArgs = listOf("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED")

val sbeCodegen by configurations.creating
val protocExe by configurations.creating
val wellKnownProtos by configurations.creating { isTransitive = false }

// Pick the protoc executable matching the build host
val protocClassifier: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val isArm = arch == "aarch64" || arch == "arm64"
    when {
        os.contains("linux") -> if (isArm) "linux-aarch_64" else "linux-x86_64"
        os.contains("mac") || os.contains("darwin") -> if (isArm) "osx-aarch_64" else "osx-x86_64"
        os.contains("windows") -> "windows-x86_64"
        else -> throw GradleException("No bundled protoc for $os/$arch")
    }
}

dependencies {
    sbeCodegen("uk.co.real-logic:sbe-tool:$sbeVersion")
    protocExe("com.google.protobuf:protoc:$protobufVersion:$protocClassifier@exe")
    wellKnownProtos("com.google.protobuf:protobuf-java:$protobufVersion")
    implementation("uk.co.real-logic:sbe-tool:$sbeVersion") // brings the Agrona runtime the codecs need
    implementation("com.google.protobuf:protobuf-java:$protobufVersion")
    implementation("org.zeromq:jeromq:0.6.0")
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 17
}

val sbeOut = layout.buildDirectory.dir("generated/sbe")
val protoOut = layout.buildDirectory.dir("generated/proto")
val protoIncludes = layout.buildDirectory.dir("proto-include")

val generateSbe by tasks.registering(JavaExec::class) {
    val schema = file("schemas/quote.xml")
    inputs.file(schema)
    outputs.dir(sbeOut)
    classpath = sbeCodegen
    mainClass = "uk.co.real_logic.sbe.SbeTool"
    jvmArgs(agronaJvmArgs)
    systemProperty("sbe.output.dir", sbeOut.get().asFile.absolutePath)
    systemProperty("sbe.target.language", "Java")
    systemProperty("sbe.validation.stop.on.error", "true")
    args(schema.absolutePath)
    doFirst { delete(sbeOut) }
}

// google/protobuf/*.proto (Timestamp etc.) ship inside protobuf-java, not with the protoc executable
val extractWellKnownProtos by tasks.registering(Sync::class) {
    from({ wellKnownProtos.map { zipTree(it) } }) {
        include("google/protobuf/*.proto")
    }
    into(protoIncludes)
}

val generateProto by tasks.registering(Exec::class) {
    dependsOn(extractWellKnownProtos)
    val schemas = file("schemas")
    inputs.file(file("schemas/order.proto"))
    inputs.files(protocExe)
    outputs.dir(protoOut)
    doFirst {
        delete(protoOut)
        protoOut.get().asFile.mkdirs()
        val protoc = protocExe.singleFile
        protoc.setExecutable(true)
        executable = protoc.absolutePath
    }
    args(
        "-I", schemas.absolutePath,
        "-I", protoIncludes.get().asFile.absolutePath,
        "--java_out=${protoOut.get().asFile.absolutePath}",
        "order.proto",
    )
    workingDir = schemas
}

sourceSets {
    main {
        java {
            srcDir(generateSbe)
            srcDir(generateProto)
        }
    }
}

application {
    mainClass = "manualtest.ManualPublisher"
    applicationDefaultJvmArgs = agronaJvmArgs
}
