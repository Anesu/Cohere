package com.cohere.flow.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.cohere.flow.asr.WordTimestamp
import com.cohere.flow.flowengine.AppStyleRule
import com.cohere.flow.flowengine.DictionaryRule
import com.cohere.flow.flowengine.VoiceSnippet
import com.cohere.flow.flowengine.WritingStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(tableName = "dictation_history")
data class DictationEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val finalText: String,
    val rawTranscript: String,
    val wordCount: Int,
    val audioDurationMs: Long,
    val latencyMs: Long,
    val modelId: String,
    val languageCode: String?,
    val transcriptMode: String,
    val appliedStyle: String,
    val targetAppPackage: String?,
    val targetAppLabel: String?,
    val isCommandMode: Boolean = false,
    val audioFilePath: String? = null,
    val wordTimestampsJson: String = "[]"
) {
    fun parsedWordTimestamps(): List<WordTimestamp> = runCatching {
        Json.decodeFromString<List<WordTimestamp>>(wordTimestampsJson)
    }.getOrDefault(emptyList())

    fun encryptedWith(vault: com.cohere.flow.security.VaultCrypto): DictationEntryEntity = copy(
        finalText = vault.encryptString(finalText),
        rawTranscript = vault.encryptString(rawTranscript),
        wordTimestampsJson = vault.encryptString(wordTimestampsJson)
    )

    fun decryptedWith(vault: com.cohere.flow.security.VaultCrypto): DictationEntryEntity = copy(
        finalText = vault.decryptString(finalText),
        rawTranscript = vault.decryptString(rawTranscript),
        wordTimestampsJson = vault.decryptString(wordTimestampsJson)
    )

    companion object {
        fun encodeTimestamps(list: List<WordTimestamp>): String =
            runCatching { Json.encodeToString(list) }.getOrDefault("[]")
    }
}

@Entity(tableName = "personal_dictionary")
data class DictionaryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val spokenForm: String,
    val replacement: String,
    val caseSensitive: Boolean = false,
    val autoLearned: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    fun toRule(): DictionaryRule = DictionaryRule(
        id = id,
        spokenForm = spokenForm,
        replacement = replacement,
        caseSensitive = caseSensitive,
        autoLearned = autoLearned
    )
}

@Entity(tableName = "voice_snippets")
data class SnippetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val triggerPhrase: String,
    val expansion: String,
    val isEnabled: Boolean = true,
    val usageCount: Int = 0
) {
    fun toSnippet(): VoiceSnippet = VoiceSnippet(
        id = id,
        triggerPhrase = triggerPhrase,
        expansion = expansion,
        isEnabled = isEnabled
    )
}

@Entity(tableName = "app_style_rules")
data class AppStyleEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val styleId: String,
    val customPrompt: String = ""
) {
    fun toRule(): AppStyleRule = AppStyleRule(
        packageName = packageName,
        appLabel = appLabel,
        style = WritingStyle.fromId(styleId),
        customPrompt = customPrompt
    )
}

@Dao
interface DictationDao {
    @Query("SELECT * FROM dictation_history ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 250): Flow<List<DictationEntryEntity>>

    @Query("SELECT * FROM dictation_history ORDER BY timestampMs DESC")
    suspend fun getAllNow(): List<DictationEntryEntity>

    @Query("SELECT * FROM dictation_history WHERE timestampMs < :cutoffMs")
    suspend fun getOlderThan(cutoffMs: Long): List<DictationEntryEntity>

    @Query("DELETE FROM dictation_history WHERE timestampMs < :cutoffMs")
    suspend fun deleteOlderThan(cutoffMs: Long)

    @Query("SELECT COALESCE(SUM(wordCount), 0) FROM dictation_history")
    fun observeTotalWords(): Flow<Long>

    @Query("SELECT COALESCE(SUM(wordCount), 0) FROM dictation_history WHERE timestampMs >= :sinceMs")
    fun observeWordsSince(sinceMs: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(audioDurationMs), 0) FROM dictation_history")
    fun observeTotalAudioMs(): Flow<Long>

    @Query("SELECT COUNT(*) FROM dictation_history")
    fun observeTotalCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: DictationEntryEntity): Long

    @Delete
    suspend fun delete(entry: DictationEntryEntity)

    @Query("DELETE FROM dictation_history")
    suspend fun clearAll()
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM personal_dictionary ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<DictionaryEntryEntity>>

    @Query("SELECT * FROM personal_dictionary")
    suspend fun getAllNow(): List<DictionaryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: DictionaryEntryEntity): Long

    @Delete
    suspend fun delete(entry: DictionaryEntryEntity)

    @Query("SELECT COUNT(*) FROM personal_dictionary")
    suspend fun count(): Int
}

@Dao
interface SnippetDao {
    @Query("SELECT * FROM voice_snippets ORDER BY triggerPhrase ASC")
    fun observeAll(): Flow<List<SnippetEntity>>

    @Query("SELECT * FROM voice_snippets WHERE isEnabled = 1")
    suspend fun getEnabledNow(): List<SnippetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SnippetEntity): Long

    @Query("UPDATE voice_snippets SET usageCount = usageCount + 1 WHERE id = :id")
    suspend fun incrementUsage(id: Long)

    @Delete
    suspend fun delete(entity: SnippetEntity)

    @Query("SELECT COUNT(*) FROM voice_snippets")
    suspend fun count(): Int
}

@Dao
interface AppStyleDao {
    @Query("SELECT * FROM app_style_rules ORDER BY appLabel ASC")
    fun observeAll(): Flow<List<AppStyleEntity>>

    @Query("SELECT * FROM app_style_rules")
    suspend fun getAllNow(): List<AppStyleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppStyleEntity)

    @Delete
    suspend fun delete(entity: AppStyleEntity)
}

@Database(
    entities = [
        DictationEntryEntity::class,
        DictionaryEntryEntity::class,
        SnippetEntity::class,
        AppStyleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FlowDatabase : RoomDatabase() {
    abstract fun dictationDao(): DictationDao
    abstract fun dictionaryDao(): DictionaryDao
    abstract fun snippetDao(): SnippetDao
    abstract fun appStyleDao(): AppStyleDao

    companion object {
        @Volatile
        private var INSTANCE: FlowDatabase? = null

        fun getInstance(context: Context): FlowDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FlowDatabase::class.java,
                    "cohere_flow.db"
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}
