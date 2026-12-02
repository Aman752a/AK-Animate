plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.akstudio.animate.core.rendering"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  implementation(project(":core:model"))
  implementation(project(":core:common"))
  implementation(project(":feature:rigging"))
  implementation(project(":feature:audio"))
  implementation(libs.androidx.core.ktx)
  testImplementation(libs.junit)
}
