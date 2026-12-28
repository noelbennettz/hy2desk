import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// Marketing/app version shown in the UI and used for Windows/Linux packages.
val appVersion = "0.1.0"
// jpackage on macOS rejects a leading zero in --app-version ("0.1.0"), so the
// app bundle and DMG use 1.0.0 for this first release.
val macPackageVersion = "1.0.0"
val isMacBuild = System.getProperty("os.name").lowercase().contains("mac")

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
    implementation("com.google.zxing:core:3.5.4")
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    useJUnit()
    systemProperty("hy2desk.test.systemProxy", (project.findProperty("hy2deskTestSystemProxy") as String?) ?: "")
}

// jpackage's Linux desktop template lacks StartupWMClass and URL schemes;
// patch the built deb so the dock icon and scheme handlers work from install.
val patchDebDesktop = tasks.register<Exec>("patchDebDesktop") {
    val isLinux = System.getProperty("os.name").lowercase().contains("linux")
    onlyIf { isLinux && layout.buildDirectory.dir("compose/binaries/main/deb").get().asFile
        .listFiles { file -> file.extension == "deb" }?.isNotEmpty() == true }
    workingDir = rootProject.projectDir
    commandLine("bash", rootProject.file("scripts/patch-deb-desktop.sh").absolutePath)
}

tasks.matching { it.name == "packageDeb" }.configureEach {
    finalizedBy(patchDebDesktop)
}

compose.desktop {
    application {
        mainClass = "us.leaf3stones.hy2desk.MainKt"

        jvmArgs += listOf("-Dfile.encoding=UTF-8", "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "hy2desk"
            packageVersion = if (isMacBuild) macPackageVersion else appVersion
            description = "A simple Hysteria 2 desktop client: HTTP and SOCKS5 proxy only."
            vendor = "hy2desk contributors"
            copyright = "Copyright (C) 2026 the hy2desk contributors. AGPL-3.0."

            linux {
                packageName = "hy2desk"
                menuGroup = "Network"
                shortcut = true
                debMaintainer = "hy2desk contributors"
                appCategory = "Network"
                iconFile.set(project.file("src/main/resources/icons/icon.png"))
            }
            windows {
                menuGroup = "hy2desk"
                shortcut = true
                upgradeUuid = "6b0f0a9e-4f8e-4c32-9d4e-2c5b7a1f3c11"
                iconFile.set(project.file("src/main/resources/icons/icon.ico"))
            }
            macOS {
                bundleID = "us.leaf3stones.hy2desk"
                dockName = "hy2desk"
                packageName = "hy2desk"
                minimumSystemVersion = "12.0"
                appCategory = "public.app-category.utilities"
                iconFile.set(project.file("src/main/resources/icons/icon.icns"))
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array>
                          <dict>
                            <key>CFBundleURLName</key>
                            <string>us.leaf3stones.hy2desk</string>
                            <key>CFBundleURLSchemes</key>
                            <array>
                              <string>hysteria2</string>
                              <string>hy2</string>
                            </array>
                          </dict>
                        </array>
                    """.trimIndent()
                }
            }
        }
    }
}
