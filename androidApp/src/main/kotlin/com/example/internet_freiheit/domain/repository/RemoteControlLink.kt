package com.example.internet_freiheit.domain.repository

import com.example.internet_freiheit.domain.model.RemoteConnection
import kotlinx.coroutines.flow.StateFlow

/** The live connection that receives commands from the parent's phone. */
interface RemoteControlLink {
    val connection: StateFlow<RemoteConnection>

    /** Starts listening; does nothing if already running. Follows pairing changes by itself. */
    fun start()
}
