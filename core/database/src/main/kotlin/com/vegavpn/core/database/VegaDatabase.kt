package com.vegavpn.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vegavpn.core.crypto.TinkKeystoreCipher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

/**
 * Legacy v1 -> v2 migration safety net.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE servers ADD COLUMN verificationState TEXT NOT NULL DEFAULT 'UNVERIFIED'")
    }
}

/**
 * Lossless Room schema migration v2 -> v3 adding per-server engine override
 * (`preferredEngineOverride`) and favorite drag-reorder index (`favoriteOrder`).
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE servers ADD COLUMN preferredEngineOverride TEXT NOT NULL DEFAULT 'AUTO'")
        db.execSQL("ALTER TABLE servers ADD COLUMN favoriteOrder INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * Lossless Room schema migration v3 -> v4 removing legacy MTProto columns and rows
 * while preserving 100% of VPN servers, metrics, favorites, and overrides.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS servers_new (
                id TEXT NOT NULL PRIMARY KEY,
                canonicalHash TEXT NOT NULL,
                name TEXT NOT NULL,
                engineId TEXT NOT NULL,
                protocol TEXT NOT NULL,
                transport TEXT NOT NULL,
                security TEXT NOT NULL,
                host TEXT NOT NULL,
                port INTEGER NOT NULL,
                countryCode TEXT,
                sni TEXT,
                tagsCsv TEXT NOT NULL,
                subscriptionId TEXT,
                credentialProfileId TEXT,
                authRequirement TEXT NOT NULL,
                capabilityFlagsCsv TEXT NOT NULL,
                isFavorite INTEGER NOT NULL,
                isUserRenamed INTEGER NOT NULL,
                isEnabled INTEGER NOT NULL,
                customDns TEXT,
                mtu INTEGER,
                warningsJson TEXT NOT NULL,
                lastLatencyMs INTEGER,
                lastJitterMs INTEGER,
                lastLossPercent REAL,
                lastThroughputKbps INTEGER,
                lastDnsMs INTEGER,
                reliabilityScore REAL NOT NULL,
                lastTestedAtEpochMs INTEGER,
                lastConnectedAtEpochMs INTEGER,
                createdAtEpochMs INTEGER NOT NULL,
                updatedAtEpochMs INTEGER NOT NULL,
                consecutiveFailures INTEGER NOT NULL,
                circuitBrokenUntilEpochMs INTEGER,
                hasInlineSecrets INTEGER NOT NULL,
                encryptedRawPayload BLOB,
                verificationState TEXT NOT NULL DEFAULT 'UNVERIFIED',
                preferredEngineOverride TEXT NOT NULL DEFAULT 'AUTO',
                favoriteOrder INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO servers_new (
                id, canonicalHash, name, engineId, protocol, transport, security, host, port,
                countryCode, sni, tagsCsv, subscriptionId, credentialProfileId, authRequirement,
                capabilityFlagsCsv, isFavorite, isUserRenamed, isEnabled, customDns, mtu,
                warningsJson, lastLatencyMs, lastJitterMs, lastLossPercent, lastThroughputKbps,
                lastDnsMs, reliabilityScore, lastTestedAtEpochMs, lastConnectedAtEpochMs,
                createdAtEpochMs, updatedAtEpochMs, consecutiveFailures, circuitBrokenUntilEpochMs,
                hasInlineSecrets, encryptedRawPayload, verificationState, preferredEngineOverride,
                favoriteOrder
            )
            SELECT
                id, canonicalHash, name, engineId, protocol, transport, security, host, port,
                countryCode, sni, tagsCsv, subscriptionId, credentialProfileId, authRequirement,
                capabilityFlagsCsv, isFavorite, isUserRenamed, isEnabled, customDns, mtu,
                warningsJson, lastLatencyMs, lastJitterMs, lastLossPercent, lastThroughputKbps,
                lastDnsMs, reliabilityScore, lastTestedAtEpochMs, lastConnectedAtEpochMs,
                createdAtEpochMs, updatedAtEpochMs, consecutiveFailures, circuitBrokenUntilEpochMs,
                hasInlineSecrets, encryptedRawPayload, verificationState, preferredEngineOverride,
                favoriteOrder
            FROM servers
            WHERE engineId != 'MTPROTO'
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE servers")
        db.execSQL("ALTER TABLE servers_new RENAME TO servers")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_servers_canonicalHash ON servers (canonicalHash)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_servers_engineId ON servers (engineId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_servers_subscriptionId ON servers (subscriptionId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_servers_isFavorite ON servers (isFavorite)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_servers_lastLatencyMs ON servers (lastLatencyMs)")
        db.execSQL("INSERT INTO servers_fts(servers_fts) VALUES('rebuild')")
    }
}

@Database(
    entities = [
        ServerEntity::class,
        ServerFtsEntity::class,
        SubscriptionEntity::class,
        CredentialEntity::class,
        ConnectionHistoryEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class VegaDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun credentialDao(): CredentialDao
    abstract fun historyDao(): ConnectionHistoryDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideVegaDatabase(
        @ApplicationContext context: Context,
        keyCipher: TinkKeystoreCipher,
    ): VegaDatabase {
        runCatching { System.loadLibrary("sqlcipher") }
        val passphrase = keyCipher.getOrCreateDatabasePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        return Room.databaseBuilder(context, VegaDatabase::class.java, "vega_vault.db")
            .openHelperFactory(factory)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .fallbackToDestructiveMigrationOnDowngrade(true)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        runCatching { db.setForeignKeyConstraintsEnabled(true) }
                        // SQLCipher PRAGMAs that return result rows MUST use query(), NEVER execSQL().
                        runCatching {
                            db.query("PRAGMA secure_delete=ON;").use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0)
                            }
                        }
                    }
                },
            )
            .build()
    }

    @Provides
    fun provideServerDao(db: VegaDatabase): ServerDao = db.serverDao()

    @Provides
    fun provideSubscriptionDao(db: VegaDatabase): SubscriptionDao = db.subscriptionDao()

    @Provides
    fun provideCredentialDao(db: VegaDatabase): CredentialDao = db.credentialDao()

    @Provides
    fun provideHistoryDao(db: VegaDatabase): ConnectionHistoryDao = db.historyDao()
}
