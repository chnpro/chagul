package rocks.pkb.plektra

import android.content.Context
import java.io.File
import rocks.pkb.plektra.dictionaries.DictionaryRepositoryManager

/** One entry in the isolated app's custom dictionary directory. Never replaces an asset. */
internal fun installTestDictionary(context: Context, language: String, word: String): File {
    require(language.matches(Regex("[a-z]{2}")) && word.matches(Regex("[a-z]+")))
    val file = File(context.filesDir, "dictionaries_serialized/custom/${language}_base.dict")
    file.parentFile!!.mkdirs()
    check(file.createNewFile())
    file.writeText("""{"normalizedIndex":{"$word":[{"word":"$word","frequency":250,"source":0}]},"prefixCache":{}}""")
    file.inputStream().use(DictionaryRepositoryManager::validateDictionaryStream)
    return file
}
