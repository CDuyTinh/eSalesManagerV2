// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.roborazzi) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.baselineprofile) apply false
}

// Same pin as MyeSalesSFA: AGP 9.2.1 compiles with Kotlin 2.2.0, which cannot read
// class metadata newer than 2.3.0. Left alone, transitive dependencies drag
// kotlin-stdlib up to 2.4.0 and every file that touches `Unit` fails to compile.
// Read once here: inside allprojects {} `libs` would be each subproject's own.
val kotlinStdlib = libs.versions.kotlinStdlib.get()
allprojects {
    configurations.configureEach {
        // Not detekt's own classpath: it runs its own, newer Kotlin compiler in a
        // separate worker, and never meets the app's code as compiled classes.
        if (!name.startsWith("detekt")) {
            resolutionStrategy {
                force("org.jetbrains.kotlin:kotlin-stdlib:$kotlinStdlib")
            }
        }
    }
}

// Static analysis: ./gradlew detekt (add --auto-correct to fix formatting).
// Rules: detekt's defaults, ktlint's formatting rules and the Compose rules,
// adjusted in config/detekt/detekt.yml, as in MyeSalesSFA. Findings that
// predate the tool are listed in app/detekt-baseline.xml, so the build fails
// on new ones only.
subprojects {
    apply(plugin = "dev.detekt")
    extensions.configure<dev.detekt.gradle.extensions.DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        baseline.set(file("detekt-baseline.xml"))
        parallel.set(true)
    }
    dependencies {
        "detektPlugins"(rootProject.libs.detekt.ktlint.wrapper)
        "detektPlugins"(rootProject.libs.compose.rules.detekt)
    }
}

// Test coverage with Kover, on the debug unit tests:
//   ./gradlew :app:koverHtmlReportUnit     app/build/reports/kover/htmlUnit/index.html
//   ./gradlew :app:koverLogUnit            the line coverage, printed
// Generated code is left out, as in MyeSalesSFA.
// :baselineprofile is left out: it holds device journeys, not tests of the app.
subprojects {
    if (name == "baselineprofile") return@subprojects
    apply(plugin = "org.jetbrains.kotlinx.kover")
    extensions.configure<kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension> {
        currentProject {
            createVariant("unit") { add("debug") }
        }
        reports {
            filters {
                excludes {
                    classes(
                        "*_Factory", "*_Factory\$*", "*_MembersInjector", "*_Provide*Factory*",
                        "Hilt_*", "*_HiltModules*", "*_HiltComponents*", "Dagger*", "*_GeneratedInjector",
                        "hilt_aggregated_deps.*", "dagger.hilt.internal.*",
                        "*_Impl", "*_Impl\$*",
                        "*.R", "*.R\$*", "*.BuildConfig",
                        "*ComposableSingletons*", "*\$\$serializer",
                        // Sample data for the previews, which only the screenshot tests draw.
                        "*.PreviewSamples",
                    )
                    annotatedBy("androidx.compose.ui.tooling.preview.Preview")
                }
            }
            // A floor just under where coverage stands (2026-12): it can rise, not slip.
            verify {
                rule("Whole app") { minBound(41) }
            }
        }
    }
}
