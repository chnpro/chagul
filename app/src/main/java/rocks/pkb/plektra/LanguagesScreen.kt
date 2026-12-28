package rocks.pkb.plektra

import android.content.Context
import android.content.Intent
import rocks.pkb.plektra.SettingsManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import rocks.pkb.plektra.R
import java.util.Locale

/**
 * Screen for managing input method subtypes (languages).
 * Allows adding/removing languages that have dictionaries but are not system languages.
 */
@Composable
fun LanguagesScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    
    // Get available dictionaries from assets (dictionaries_serialized folder)
    val availableDictionaries = remember {
        getAvailableDictionaries(context)
    }
    
    // Get system locales
    val systemLocales = remember {
        context.applicationContext.resources.configuration.locales.let { locales ->
            (0 until locales.size()).map { locales[it].language.lowercase() }.toSet()
        }
    }
    
    // Get currently enabled subtypes
    var enabledSubtypes by remember {
        mutableStateOf(getEnabledSubtypes(context))
    }
    
    // Filter: only show languages that have dictionaries but are NOT system languages
    val availableLanguages = availableDictionaries.filter { 
        it !in systemLocales && !AppLocaleManager.isFrench(it)
    }.sorted()
    
    Scaffold(
        topBar = {
            PlektraSettingsHeader(
                title = stringResource(R.string.languages_title),
                onBack = { (context as? android.app.Activity)?.finish() }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
        ) {
            // Description
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = stringResource(R.string.languages_description),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            
            // Language list
            if (availableLanguages.isEmpty()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.languages_no_available),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                availableLanguages.forEach { languageCode ->
                    val isEnabled = enabledSubtypes.contains(languageCode)
                    LanguageSubtypeItem(
                        languageCode = languageCode,
                        isEnabled = isEnabled,
                        onToggle = { enabled ->
                            if (enabled) {
                                addSubtype(context, languageCode)
                            } else {
                                removeSubtype(context, languageCode)
                            }
                            enabledSubtypes = getEnabledSubtypes(context)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageSubtypeItem(
    languageCode: String,
    isEnabled: Boolean,
    onToggle: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val languageName = getLanguageDisplayName(context, languageCode)
    
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = languageName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Text(
                    text = languageCode.uppercase(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Switch(
                checked = isEnabled,
                onCheckedChange = onToggle
            )
        }
    }
}

/**
 * Get available dictionaries from assets (dictionaries_serialized folder).
 * Reads all files matching the pattern "*_base.dict" and extracts language codes.
 */
private fun getAvailableDictionaries(context: Context): List<String> {
    return try {
        val assets = context.assets
        val files = assets.list("common/dictionaries_serialized") ?: emptyArray()
        val localDir = java.io.File(context.filesDir, "dictionaries_serialized/custom")
        val localFiles = localDir.listFiles { file ->
            file.isFile && file.name.endsWith("_base.dict")
        }?.map { it.name } ?: emptyList()
        (files.toList() + localFiles)
            .filter { it.endsWith("_base.dict") }
            .map { it.removeSuffix("_base.dict") }
            .filter { it != "user" } // Exclude user_defaults if present
            .sorted()
    } catch (e: Exception) {
        android.util.Log.e("LanguagesScreen", "Error reading dictionaries_serialized")
        emptyList()
    }
}

/**
 * Get language display name.
 * First tries to get from string resources, then falls back to locale display name.
 */
private fun getLanguageDisplayName(context: Context, languageCode: String): String {
    // Try to get from string resources first
    val resourceName = "input_method_name_$languageCode"
    val resourceId = context.resources.getIdentifier(
        resourceName, "string", context.packageName
    )
    if (resourceId != 0) {
        return context.getString(resourceId)
    }
    
    // Fallback to locale display name
    return try {
        val locale = Locale.forLanguageTag(languageCode)
        locale.getDisplayLanguage(locale).replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(locale) else it.toString()
        }
    } catch (e: Exception) {
        languageCode.uppercase()
    }
}

/**
 * Get currently enabled subtypes for Plektra IME.
 * Returns only the additional subtypes (not those declared in XML).
 */
private fun getEnabledSubtypes(context: Context): Set<String> =
    SettingsManager.getAdditionalImeSubtypes(context)

/**
 * Add a subtype for the given language.
 */
private fun addSubtype(context: Context, languageCode: String) {
    // Get current additional subtypes from SharedPreferences
    val currentAdditionalSubtypes = SettingsManager.getAdditionalImeSubtypes(context)
    
    // Check if subtype already exists
    if (currentAdditionalSubtypes.contains(languageCode)) {
        return // Already exists
    }
    
    // Get all current additional subtypes and add the new one
    val updatedAdditionalSubtypes = currentAdditionalSubtypes + languageCode
    
    // Save to SharedPreferences and notify IME service
    try {
        SettingsManager.setAdditionalImeSubtypes(context, updatedAdditionalSubtypes)
        
        // Send broadcast to IME service to update subtypes
        val intent = Intent(AppBroadcastActions.ADDITIONAL_SUBTYPES_UPDATED).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
    } catch (e: Exception) {
        android.util.Log.e("LanguagesScreen", "Error saving subtypes")
    }
}

/**
 * Remove a subtype for the given language.
 */
private fun removeSubtype(context: Context, languageCode: String) {
    // Get current additional subtypes from SharedPreferences
    val currentAdditionalSubtypes = SettingsManager.getAdditionalImeSubtypes(context)
    
    // Filter out the subtype for this language
    val updatedAdditionalSubtypes = currentAdditionalSubtypes - languageCode
    
    // Save to SharedPreferences and notify IME service
    try {
        SettingsManager.setAdditionalImeSubtypes(context, updatedAdditionalSubtypes)
        
        // Send broadcast to IME service to update subtypes
        val intent = Intent(AppBroadcastActions.ADDITIONAL_SUBTYPES_UPDATED).apply {
            setPackage(context.packageName)
        }
        context.sendBroadcast(intent)
    } catch (e: Exception) {
        android.util.Log.e("LanguagesScreen", "Error saving subtypes")
    }
}


/**
 * Get locale tag for language code (e.g., "ru" -> "ru_RU").
 * Uses a mapping for common languages, falls back to language code if not found.
 */
private fun getLocaleTagForLanguage(languageCode: String): String {
    // Map common language codes to full locale tags
    // This mapping can be extended as needed
    val localeMap = mapOf(
        "ru" to "ru_RU",
        "pt" to "pt_PT",
        "de" to "de_DE",
        "da" to "da_DK",
        "no" to "no_NO",
        "nb" to "nb_NO",
        "nn" to "nn_NO",
        "es" to "es_ES",
        "pl" to "pl_PL",
        "it" to "it_IT",
        "en" to "en_US"
    )
    return localeMap[languageCode.lowercase()] ?: languageCode
}

/**
 * Get subtype name resource ID for language.
 * Falls back to default input method name if resource not found.
 */
private fun getSubtypeNameResourceId(context: Context, languageCode: String): Int {
    val resourceName = "input_method_name_$languageCode"
    return context.resources.getIdentifier(
        resourceName, "string", context.packageName
    ).takeIf { it != 0 } ?: R.string.input_method_name
}
