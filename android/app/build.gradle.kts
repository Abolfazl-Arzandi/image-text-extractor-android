import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// "1.2" -> 10200, "1.3" -> 10300: versionCode automatically grows with
// versionName so the updater can always install a newer APK in place.
fun versionCodeFor(name: String): Int {
    val parts = name.trim().removePrefix("v").substringBefore("-").split(".")
    fun part(i: Int) = parts.getOrNull(i)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
    return part(0) * 10000 + part(1) * 100 + part(2)
}

val appVersionName = "1.2"

// Persistent release signing key: every release signed with this key can be
// installed as an in-place update (keeping keys and settings). CI provides the
// values from GitHub Secrets as environment variables; local builds read the
// ignored ../signing/keystore.properties file.
val localSigningDir = rootProject.file("../signing")
val localSigningProps = Properties().apply {
    val f = File(localSigningDir, "keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun signingValue(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: localSigningProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val releaseStoreFile: File? = signingValue("ANDROID_KEYSTORE_PATH", "storeFile")?.let { path ->
    val f = File(path)
    if (f.isAbsolute) f else File(localSigningDir, path)
}?.takeIf { it.exists() }
val releaseStorePassword = signingValue("ANDROID_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("ANDROID_KEY_ALIAS", "keyAlias") ?: "imagetools"
val releaseKeyPassword = signingValue("ANDROID_KEY_PASSWORD", "keyPassword") ?: releaseStorePassword
val hasReleaseSigning = releaseStoreFile != null && !releaseStorePassword.isNullOrBlank()

android {
    namespace = "com.imagetools.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.imagetools.app"
        minSdk = 26
        targetSdk = 35
        versionCode = versionCodeFor(appVersionName)
        versionName = appVersionName
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
