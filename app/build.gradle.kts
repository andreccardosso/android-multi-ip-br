plugins {
    id("com.android.application")
}

android {
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    namespace = "br.com.androidmultiipbr"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.androidmultiipbr"
        minSdk = 24
        // O motor virtual ainda não suporta targetSdk 34+.
        targetSdk = 33
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "1.0.0"
    }

    // A chave de assinatura vem de variáveis de ambiente e nunca é gravada no repositório.
    val keystore = System.getenv("KEYSTORE_FILE")
    if (keystore != null) {
        signingConfigs.create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "multiip"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
        buildTypes.getByName("release") { signingConfig = signingConfigs.getByName("release") }
    }

    // Distribuição direta por APK: o targetSdk 33 é exigido pelo motor virtual.
    lint { checkReleaseBuilds = false }
}


dependencies {
    // Motor VirtualApp: AAR gerado pelo workflow a partir do commit fixado.
    implementation(files("libs/virtualapp.aar"))
    implementation("me.weishu.exposed:exposed-core:0.8.1") {
        exclude(group = "me.weishu", module = "free_reflection")
        exclude(group = "me.weishu", module = "epic")
        exclude(group = "me.weishu.exposed", module = "exposed-xposedapi")
    }
    implementation("me.weishu:free_reflection:3.0.1")
    implementation("me.weishu:epic:0.11.1")
    implementation("me.weishu.exposed:exposed-xposedapi:0.4.6")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.1")
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.3")
}
