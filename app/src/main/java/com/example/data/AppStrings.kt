package com.example.data

import com.example.model.AppDestination

data class AppLanguageOption(val code: String, val nativeName: String)

object AppStrings {
    val supportedLanguages = listOf(
        AppLanguageOption("en", "English"),
        AppLanguageOption("es", "Español"),
        AppLanguageOption("hi", "हिन्दी")
    )

    fun destinationLabel(dest: AppDestination, lang: String): String = when (lang) {
        "es" -> when (dest) {
            AppDestination.DASHBOARD -> "Panel"
            AppDestination.EXE_ANALYSIS -> "Analizador EXE"
            AppDestination.SOURCE_REBUILD -> "Reconstructor Android"
            AppDestination.WEB_TO_APK -> "Web a APK"
            AppDestination.BUILD_CENTER -> "Centro de Compilación"
            AppDestination.SECURITY_SCAN -> "Laboratorio Seguridad"
            AppDestination.BATCH_ANALYSIS -> "Análisis por Lotes"
            AppDestination.ICON_GENERATOR -> "Generador de Iconos"
            AppDestination.HISTORY -> "Historial"
            AppDestination.AI_ASSISTANT -> "Asistente IA"
            AppDestination.SETTINGS -> "Ajustes"
            AppDestination.HELP -> "Ayuda y Docs"
        }
        "hi" -> when (dest) {
            AppDestination.DASHBOARD -> "डैशबोर्ड"
            AppDestination.EXE_ANALYSIS -> "EXE विश्लेषक"
            AppDestination.SOURCE_REBUILD -> "Android रीबिल्डर"
            AppDestination.WEB_TO_APK -> "Web से APK"
            AppDestination.BUILD_CENTER -> "बिल्ड सेंटर"
            AppDestination.SECURITY_SCAN -> "सुरक्षा लैब"
            AppDestination.BATCH_ANALYSIS -> "बैच विश्लेषण"
            AppDestination.ICON_GENERATOR -> "आइकन जेनरेटर"
            AppDestination.HISTORY -> "प्रोजेक्ट इतिहास"
            AppDestination.AI_ASSISTANT -> "AI सहायक"
            AppDestination.SETTINGS -> "सेटिंग्स"
            AppDestination.HELP -> "सहायता व दस्तावेज़"
        }
        else -> dest.label
    }

    fun destinationPurpose(dest: AppDestination, lang: String): String = when (lang) {
        "es" -> when (dest) {
            AppDestination.DASHBOARD -> "Resumen del proyecto"
            AppDestination.EXE_ANALYSIS -> "Inspeccionar archivos Windows"
            AppDestination.SOURCE_REBUILD -> "Migrar código fuente"
            AppDestination.WEB_TO_APK -> "Empaquetar apps web"
            AppDestination.BUILD_CENTER -> "Windows, firma y CI"
            AppDestination.SECURITY_SCAN -> "Permisos APK y malware"
            AppDestination.BATCH_ANALYSIS -> "Múltiples archivos"
            AppDestination.ICON_GENERATOR -> "Iconos adaptativos"
            AppDestination.HISTORY -> "Trabajos anteriores"
            AppDestination.AI_ASSISTANT -> "Soporte Gemini y voz"
            AppDestination.SETTINGS -> "Cuenta, idioma y Gemini"
            AppDestination.HELP -> "Guías y seguridad"
        }
        "hi" -> when (dest) {
            AppDestination.DASHBOARD -> "प्रोजेक्ट अवलोकन"
            AppDestination.EXE_ANALYSIS -> "Windows फ़ाइल निरीक्षण"
            AppDestination.SOURCE_REBUILD -> "सोर्स कोड माइग्रेशन"
            AppDestination.WEB_TO_APK -> "वेब ऐप पैकेजिंग"
            AppDestination.BUILD_CENTER -> "Windows, साइनिंग व CI"
            AppDestination.SECURITY_SCAN -> "APK अनुमतियाँ व मैलवेयर"
            AppDestination.BATCH_ANALYSIS -> "मल्टी-फ़ाइल स्कैन"
            AppDestination.ICON_GENERATOR -> "अनुकूली लॉन्चर आइकन"
            AppDestination.HISTORY -> "पिछले कार्य"
            AppDestination.AI_ASSISTANT -> "Gemini व वॉइस सहायता"
            AppDestination.SETTINGS -> "खाता, भाषा व Gemini"
            AppDestination.HELP -> "मार्गदर्शिका व सुरक्षा"
        }
        else -> dest.purpose
    }
}
