package com.vegavpn.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vegavpn.core.crypto.TinkKeystoreCipher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Database(
    entities = [
        ServerEntity::class,
        ServerFtsEntity::class,
        SubscriptionEntity::class,
        CredentialEntity::class,
        ConnectionHistoryEntity::class,
    ],
    version = 2,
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
        System.loadLibrary("sqlcipher")
        val passphrase = keyCipher.getOrCreateDatabasePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)
        return Room.databaseBuilder(context, VegaDatabase::class.java, "vega_vault.db")
            .openHelperFactory(factory)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .fallbackToDestructiveMigrationOnDowngrade(true)
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        db.execSQL("PRAGMA foreign_keys=ON;")
                        db.execSQL("PRAGMA secure_delete=ON;")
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
