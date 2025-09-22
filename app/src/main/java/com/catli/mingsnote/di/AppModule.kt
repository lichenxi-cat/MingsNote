package com.catli.mingsnote.di

import android.content.Context
import com.catli.mingsnote.data.database.NoteDao
import com.catli.mingsnote.data.database.NoteDatabase
import com.catli.mingsnote.data.repository.NoteRepository
import com.catli.mingsnote.service.TimeParserService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideNoteDatabase(@ApplicationContext context: Context): NoteDatabase {
        return NoteDatabase.getDatabase(context)
    }

    @Provides
    @Singleton
    fun provideNoteDao(database: NoteDatabase): NoteDao {
        return database.noteDao()
    }

    @Provides
    @Singleton
    fun provideNoteRepository(noteDao: NoteDao): NoteRepository {
        return NoteRepository(noteDao)
    }

    @Provides
    @Singleton
    fun provideTimeParserService(): TimeParserService {
        return TimeParserService()
    }
}