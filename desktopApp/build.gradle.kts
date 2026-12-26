import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("net.java.dev.jna:jna:5.19.1")
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
    systemProperty("hy2desk.test.systemProxy", (project.findProperty("hy2deskTestSystemProxy") as String?) ?: "")
}

compose.desktop {
    application {
        mainClass = "us.leaf3stones.hy2desk.MainKt"

        jvmArgs += listOf("-Dfile.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "hy2desk"
            packageVersion = "0.1.0"
            description = "A simple Hysteria 2 desktop client: HTTP and SOCKS5 proxy only."
            vendor = "hy2desk contributors"
            copyright = "Copyright (C) 2026 the hy2desk contributors. AGPL-3.0."

            linux {
                packageName = "hy2desk"
                menuGroup = "Network"
                shortcut = true
                debMaintainer = "hy2desk contributors"
                appCategory = "Network"
            }
            windows {
                menuGroup = "hy2desk"
                shortcut = true
                upgradeUuid = "6b0f0a9e-4f8e-4c32-9d4e-2c5b7a1f3c11"
            }
            macOS {
                bundleID = "us.leaf3stones.hy2desk"
                dockName = "hy2desk"
                packageName = "hy2desk"
            }
        }
    }
}
