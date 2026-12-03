plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.redsensoresmovil"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.redsensoresmovil"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    // HiveMQ usa Netty, y varios jar de Netty traen archivos con el mismo
    // nombre dentro de META-INF. Al empaquetar el APK chocarian entre si, y la
    // app no los necesita, asi que se excluyen.
    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties"
            )
        }
    }

    // Pruebas unitarias (corren en la laptop, no en el celular):
    // las clases de Android (por ejemplo Log) devuelven valores vacios en vez
    // de fallar con "Method ... not mocked".
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    // Cliente MQTT (TCP) para hablar con Mosquitto
    implementation(libs.hivemq.mqtt.client)
    testImplementation(libs.junit)
    // org.json real para las pruebas en la laptop (el de Android solo existe en el celular)
    testImplementation(libs.org.json)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
