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
