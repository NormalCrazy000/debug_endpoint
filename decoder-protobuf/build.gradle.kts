// decoder-protobuf: dynamic protobuf decoder; bundles protoc so no system install is needed
dependencies {
    api(project(":core"))
    implementation(libs.protobuf.java)
}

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

val protocExe by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    protocExe("com.google.protobuf:protoc:${libs.versions.protobuf.get()}:$protocClassifier@exe")
}

val bundledProtocDir = layout.buildDirectory.dir("generated/protoc")

val bundleProtoc by tasks.registering(Sync::class) {
    from(protocExe) {
        rename { "protoc" }
    }
    into(bundledProtocDir.map { it.dir("protoc") })
    filePermissions { unix("rwxr-xr-x") }
}

sourceSets {
    main {
        resources {
            srcDir(bundledProtocDir)
        }
    }
    test {
        resources {
            srcDir(rootProject.file("samples"))
        }
    }
}

tasks.processResources {
    dependsOn(bundleProtoc)
}
