package io.homeassistant.companion.android.wireguard.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.homeassistant.companion.android.common.data.servers.ActiveVpnUrlProvider
import io.homeassistant.companion.android.wireguard.network.SmartVpnController
import javax.inject.Singleton

/**
 * Hilt bindings exposing [SmartVpnController] to `:common` via [ActiveVpnUrlProvider].
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class WireGuardModule {

    @Binds
    @Singleton
    abstract fun bindActiveVpnUrlProvider(controller: SmartVpnController): ActiveVpnUrlProvider
}
