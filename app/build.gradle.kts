import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

android {
    namespace = "com.example.arcoredemo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.arcoredemo"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // Override at install time with adb reverse tcp:7860 tcp:7860, or edit
        // here to your Mac's LAN IP if you'd rather not use adb reverse.
        buildConfigField("String", "BAMM_BACKEND_URL", "\"http://localhost:7860\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets["main"].java.srcDirs("src/main/kotlin")

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.arsceneview)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
}

// Fails the build with a clear message if either rig .glb is missing rather than letting
// the runtime crash on first frame. SMPL is required (default rig); Soldier is required
// because the UI's rig switcher will load it.
val verifyRigModels by tasks.registering {
    val files = listOf(
        layout.projectDirectory.file("src/main/assets/models/smpl.glb").asFile,
        layout.projectDirectory.file("src/main/assets/models/soldier.glb").asFile,
        layout.projectDirectory.file("src/main/assets/models/scene.glb").asFile,
    )
    doLast {
        for (f in files) {
            if (!f.exists() || f.length() == 0L) {
                throw GradleException(
                    "Missing or empty rig asset: $f. " +
                        "Drop the .glb (smpl_neutral.glb / Soldier.glb) at this path."
                )
            }
        }
    }
}

tasks.named("preBuild") { dependsOn(verifyRigModels) }
