// app: JavaFX UI and capture controller
plugins {
    application
    alias(libs.plugins.javafx)
}

javafx {
    version = "21.0.13"
    modules("javafx.controls")
}

dependencies {
    implementation(project(":core"))
    implementation(libs.atlantafx.base)
    implementation(libs.ikonli.javafx)
    implementation(libs.ikonli.material2)
    runtimeOnly(project(":decoder-sbe"))
    runtimeOnly(project(":decoder-protobuf"))
    runtimeOnly(project(":protocol-zeromq"))
}

// Agrona 2.x (pulled in by sbe-tool) needs this export on Java 17
val agronaExport = "--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED"

application {
    mainClass = "com.endpointdebugger.app.EndpointDebuggerApp"
    applicationDefaultJvmArgs = listOf(agronaExport)
}

tasks.test {
    jvmArgs(agronaExport)
}

// Manual end-to-end probe against a running demo publisher; see ThroughputProbe
tasks.register<JavaExec>("throughputProbe") {
    group = "verification"
    description = "Subscribes to a running demo publisher and prints counters (args: port seconds)"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass = "com.endpointdebugger.app.ThroughputProbe"
    jvmArgs(agronaExport)
    workingDir = rootProject.projectDir
}
