package app.keepsake.gallery.di

/**
 * Project: Keepsake
 * File: SecurityModule
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

import android.content.Context
import android.content.SharedPreferences
import app.keepsake.gallery.data.security.AuthRepository
import app.keepsake.gallery.data.security.biometric.BiometricAuthManager
import app.keepsake.gallery.data.security.pin.PinManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AuthPreferences

@Module
@InstallIn(SingletonComponent::class)
object SecurityModule {

    @Provides
    @Singleton
    @AuthPreferences
    fun provideAuthSharedPreferences(@ApplicationContext context: Context): SharedPreferences {
        return context.getSharedPreferences("auth_preferences", Context.MODE_PRIVATE)
    }

    @Provides
    @Singleton
    fun provideBiometricAuthManager(
        @ApplicationContext context: Context,
        @AuthPreferences prefs: SharedPreferences
    ): BiometricAuthManager {
        return BiometricAuthManager(context, prefs)
    }

    @Provides
    @Singleton
    fun provideAuthRepository(
        biometricAuthManager: BiometricAuthManager,
        pinManager: PinManager
    ): AuthRepository {
        return AuthRepository(biometricAuthManager, pinManager)
    }
}
