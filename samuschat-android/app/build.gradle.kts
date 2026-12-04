import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
if (file("google-services.json").exists() && !providers.gradleProperty("skipGoogleServices").getOrElse("false").toBoolean()) { apply(plugin = "com.google.gms.google-services") }
android {
    namespace = "com.samuschat"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.samuschat"
        manifestPlaceholders["appLabel"] = "SamusChat"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "1.5.1-beta"
        val apiUrl = providers.gradleProperty("apiBaseUrl").getOrElse("https://samuschat-beta.onrender.com/")
        val parsedApiUrl = URI(apiUrl)
        require(parsedApiUrl.scheme in listOf("http", "https") && parsedApiUrl.host != null && parsedApiUrl.userInfo == null && parsedApiUrl.query == null && parsedApiUrl.fragment == null && apiUrl.endsWith('/'))
        if (gradle.startParameter.taskNames.any { it.substringAfterLast(':') in listOf("assembleRelease", "bundleRelease", "packageRelease") }) require(parsedApiUrl.scheme == "https") { "Release exige -PapiBaseUrl=https://seu-dominio/" }
        buildConfigField("String", "BASE_URL", "\"${apiUrl}\"")
        val googleClientId = providers.gradleProperty("googleClientId").getOrElse("")
        require(googleClientId.matches(Regex("[A-Za-z0-9._-]*")))
        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"${googleClientId}\"")
        val forceRelay = providers.gradleProperty("callsForceRelay").getOrElse("false")
        require(forceRelay in listOf("true", "false"))
        buildConfigField("boolean", "CALLS_FORCE_RELAY", forceRelay)
    }
    buildTypes {
        create("validation") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".validation"
            versionNameSuffix = "-validation"
            matchingFallbacks += listOf("debug")
            manifestPlaceholders["appLabel"] = "SamusChat Teste"
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.15" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.code.gson:gson:2.13.2")
    implementation("org.java-websocket:Java-WebSocket:1.6.0")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("io.github.webrtc-sdk:android:137.7151.05")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    implementation("androidx.navigation:navigation-compose:2.7.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.7.0")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.github.NaikSoftware:StompProtocolAndroid:1.6.6")
    implementation("io.reactivex.rxjava2:rxjava:2.2.21")
    implementation("io.reactivex.rxjava2:rxandroid:2.1.1")
    implementation("io.coil-kt:coil-compose:2.5.0")
    implementation("io.coil-kt:coil-gif:2.5.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("androidx.datastore:datastore-preferences:1.0.0")
    implementation(platform("com.google.firebase:firebase-bom:32.7.0"))
    implementation("com.google.firebase:firebase-messaging-ktx")
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
}
