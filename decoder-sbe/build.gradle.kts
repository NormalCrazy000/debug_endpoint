// decoder-sbe: SBE decoder using sbe-tool's OTF
dependencies {
    api(project(":core"))
    implementation(libs.sbe.tool)
}

sourceSets {
    test {
        resources {
            srcDir(rootProject.file("samples"))
        }
    }
}

// Agrona 2.x (pulled in by sbe-tool) needs this export on Java 17
tasks.test {
    jvmArgs("--add-exports=java.base/jdk.internal.misc=ALL-UNNAMED")
}
