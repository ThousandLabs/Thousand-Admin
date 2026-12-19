plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

// La page de l'appli est celle de la racine du dépôt : une seule source pour le web et l'APK.
val copierPage by tasks.registering(Sync::class) {
    from("../..") { include("index.html", "jsQR.js", "icon-192.png", "apple-touch-icon.png", "manifest.webmanifest", "stats/apps-script.gs") }
    into(layout.buildDirectory.dir("page"))
}

// Clé de signature : jamais dans ce dépôt public. Elle vient du secret GitHub CLE_APK.
val fichierCle = System.getenv("CLE_FICHIER")
val motCle = System.getenv("CLE_MOT")

android {
    namespace = "com.thousandlabs.admin"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.thousandlabs.admin"
        minSdk = 29
        targetSdk = 35
        versionCode = buildNumber
        versionName = "3.$buildNumber"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        if (!fichierCle.isNullOrEmpty()) create("release") {
            storeFile = file(fichierCle)
            storeType = "PKCS12"
            storePassword = motCle
            keyAlias = "admin"
            keyPassword = motCle
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("page").get().asFile)
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

tasks.named("preBuild") { dependsOn(copierPage) }

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.work:work-runtime:2.9.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
