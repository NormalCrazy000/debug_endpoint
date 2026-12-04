// demo-publisher: publishes sample SBE and Protobuf messages over ZeroMQ for manual checks and throughput measurement
plugins {
    application
}

dependencies {
    implementation(libs.jeromq)
    implementation(libs.protobuf.java)
    implementation(project(":decoder-protobuf"))
    testImplementation(project(":decoder-sbe"))
}

application {
    mainClass = "com.endpointdebugger.demo.DemoPublisher"
}

// run from the repo root so the default --samples directory resolves
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}

// Agrona 2.x (pulled in by sbe-tool) needs this export on Java 17
tasks.test {
    jvmArgs("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED")
}
