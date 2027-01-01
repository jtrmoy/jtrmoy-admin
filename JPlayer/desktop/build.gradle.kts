import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.jna)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
}

compose.desktop {
    application {
        mainClass = "org.jplayer.desktop.MainKt"
        jvmArgs += listOf(
            "-Xms64m",
            "-Xmx512m",
            "-XX:+UseG1GC",
        )
        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe)
            includeAllModules = true
            modules(
                "java.base",
                "java.desktop",
                "java.datatransfer",
                "java.xml",
                "java.prefs",
                "java.logging",
                "java.naming",
                "java.management",
                "java.instrument",
                "jdk.unsupported",
                "jdk.crypto.ec",
                "jdk.zipfs",
                "jdk.accessibility",
            )
            packageName = "JPlayer"
            packageVersion = "1.1.1"
            description = "JPlayer video player"
            vendor = "Jyotirmoy Mondal"
            copyright = "© 2027 Jyotirmoy Mondal"
            licenseFile.set(rootProject.file("LICENSE"))
            appResourcesRootDir.set(project.layout.projectDirectory.dir("natives"))
            windows {
                menuGroup = "JPlayer"
                upgradeUuid = "8f3c2a10-6b44-4d2e-9c71-1a7e5b90d110"
                shortcut = true
                dirChooser = true
            }
            macOS {
                bundleID = "org.jplayer.desktop"
                appCategory = "public.app-category.video"
                infoPlist {
                    extraKeysRawXml = """
                        <key>NSHumanReadableCopyright</key>
                        <string>© 2027 Jyotirmoy Mondal</string>
                        <key>CFBundleDocumentTypes</key>
                        <array>
                          <dict>
                            <key>CFBundleTypeName</key>
                            <string>Video</string>
                            <key>CFBundleTypeRole</key>
                            <string>Viewer</string>
                            <key>LSItemContentTypes</key>
                            <array>
                              <string>public.movie</string>
                              <string>public.mpeg-4</string>
                            </array>
                          </dict>
                        </array>
                    """.trimIndent()
                }
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}
