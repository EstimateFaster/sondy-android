plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "sondy.fasite.bluebridge"
    compileSdk = 35

    defaultConfig {
        applicationId = "sondy.fasite.bluebridge"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-foundation.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = false
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("prod") {
            dimension = "environment"
            buildConfigField("String", "CLOUD_BASE_URL", "\"https://sondy.fasite.cc\"")
            buildConfigField("String", "APP_LINK_HOST", "\"sondy.fasite.cc\"")
            buildConfigField("String", "APP_LINK_PATH", "\"/app/auth/callback\"")
            buildConfigField("String", "ENV_NAME", "\"production\"")
            manifestPlaceholders["appLinkHost"] = "sondy.fasite.cc"
            manifestPlaceholders["appLinkPath"] = "/app/auth/callback"
            manifestPlaceholders["appNameSuffix"] = ""
        }
        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            buildConfigField("String", "CLOUD_BASE_URL", "\"https://sondy-staging.fasite.cc\"")
            buildConfigField("String", "APP_LINK_HOST", "\"sondy-staging.fasite.cc\"")
            buildConfigField("String", "APP_LINK_PATH", "\"/app/auth/callback\"")
            buildConfigField("String", "ENV_NAME", "\"staging\"")
            manifestPlaceholders["appLinkHost"] = "sondy-staging.fasite.cc"
            manifestPlaceholders["appLinkPath"] = "/app/auth/callback"
            manifestPlaceholders["appNameSuffix"] = " Staging"
        }
    }

    signingConfigs {
        create("prodReleaseSigning") {
            val path = System.getenv("SONDY_RELEASE_STORE_FILE")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("SONDY_RELEASE_STORE_PASSWORD")
                keyAlias = System.getenv("SONDY_RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("SONDY_RELEASE_KEY_PASSWORD")
            }
        }
        create("stagingReleaseSigning") {
            val path = System.getenv("SONDY_STAGING_STORE_FILE")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("SONDY_STAGING_STORE_PASSWORD")
                keyAlias = System.getenv("SONDY_STAGING_KEY_ALIAS")
                keyPassword = System.getenv("SONDY_STAGING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "ENABLE_DEBUG_TOOLS", "true")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            buildConfigField("boolean", "ENABLE_DEBUG_TOOLS", "false")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    productFlavors.named("prod") {
        val cfg = signingConfigs.findByName("prodReleaseSigning")
        if (cfg?.storeFile != null) {
            signingConfig = cfg
        }
    }
    productFlavors.named("staging") {
        val cfg = signingConfigs.findByName("stagingReleaseSigning")
        if (cfg?.storeFile != null) {
            signingConfig = cfg
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions {
        jvmTarget = "21"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
        disable += setOf("ObsoleteLintCustomCheck", "GradleDependency", "AndroidGradlePluginVersion")
    }
}

dependencies {
    implementation(project(":engine-contract"))
    implementation(project(":core-network"))
    implementation(project(":core-data"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)
    implementation(libs.coil.compose)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.test.uiautomator)
}
