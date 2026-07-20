import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("multiplatform") version "2.3.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
    id("org.jetbrains.compose") version "1.11.1"
    id("com.google.devtools.ksp") version "2.3.9"
    id("androidx.room") version "2.8.4"
}

room {
    schemaDirectory("schemas")
}

kotlin {
    jvm("desktop")
    jvmToolchain(17)

    sourceSets {
        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")

                implementation("androidx.room:room-runtime:2.8.4")
                implementation("androidx.sqlite:sqlite-bundled:2.6.2")

                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.10.0")

                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")

                implementation("org.apache.pdfbox:pdfbox:3.0.5")

                implementation(compose.components.resources)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(kotlin("test"))
                // Room en JVM para los tests de persistencia portados.
                implementation("androidx.room:room-runtime:2.8.4")
                implementation("androidx.sqlite:sqlite-bundled:2.6.2")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            }
        }
    }
}

dependencies {
    add("kspDesktop", "androidx.room:room-compiler:2.8.4")
}

compose {
    resources {
        packageOfResClass = "com.gustavo.escaner.generated.resources"
        generateResClass =
            org.jetbrains.compose.resources.ResourcesExtension.ResourceClassGeneration.Always
    }
}

compose.desktop {
    application {
        mainClass = "com.gustavo.escaner.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)

            macOS {
                packageName = "Ventas del Dia"
                bundleID = "com.gustavo.escaner"
            }
        }
    }
}
