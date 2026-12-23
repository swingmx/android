package com.android.swingmusic.search.data

import android.content.Context
import android.net.ConnectivityManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

interface NetworkStatus {
    fun isConnected(): Boolean
}

class DeviceNetworkStatus @Inject constructor(
    @ApplicationContext private val context: Context
) : NetworkStatus {
    override fun isConnected(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null
}
