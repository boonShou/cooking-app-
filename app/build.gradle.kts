import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.gms.google.services)
    alias(libs.plugins.google.firebase.crashlytics)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val geminiApiKey = (localProperties.getProperty("GEMINI_API_KEY") ?: "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
val recipeApiKey = (localProperties.getProperty("RECIPE_API_KEY") ?: "")
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")
val useFirebaseSql = (localProperties.getProperty("USE_FIREBASE_SQL") ?: "false")
    .trim()
    .equals("true", ignoreCase = true)
val firebaseSqlEndpoint = (
    localProperties.getProperty("FIREBASE_SQL_ENDPOINT")
        ?: "http://10.0.2.2:9399/v1beta/projects/cookingrecipeui/locations/us-central1/services/cooking-recipe-service/connectors/default:executeGraphql"
    )
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "com.example.cookingrecipeui"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.cookingrecipeui"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
        buildConfigField("String", "RECIPE_API_KEY", "\"$recipeApiKey\"")
        buildConfigField("boolean", "USE_FIREBASE_SQL", useFirebaseSql.toString())
        buildConfigField("String", "FIREBASE_SQL_ENDPOINT", "\"$firebaseSqlEndpoint\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    androidResources {
        noCompress += listOf("task", "tflite", "bin")
    }

    sourceSets {
        getByName("main") {
            res.directories.addAll(
                listOf(
                    "src/main/res-layouts/auth",
                    "src/main/res-layouts/home",
                    "src/main/res-layouts/recipe",
                    "src/main/res-layouts/add_recipe",
                    "src/main/res-layouts/explore",
                    "src/main/res-layouts/ai_assistant",
                    "src/main/res-layouts/meal_planner",
                    "src/main/res-layouts/profile",
                    "src/main/res-layouts/admin",
                    "src/main/res-layouts/chef",
                    "src/main/res-layouts/common"
                )
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)
    implementation(libs.material)
    implementation(libs.gson)
    implementation(libs.coil)
    implementation(libs.coilGif)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.image.labeling)
    implementation(libs.pdfbox.android)
    implementation("com.google.mediapipe:tasks-genai:0.10.24")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
}