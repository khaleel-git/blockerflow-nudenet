package eu.khaleel.blockerflow.vision

import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import java.util.concurrent.Executor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.Mockito.mock
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`

/**
 * Play, 1.0.27, Redmi (emerald, pond), 2026-11-09: RuntimeException in
 * LoadedApk$ServiceDispatcher.validate from VisionClient.bind (decoded with the 1.0.27 mapping).
 * A bind that returns false (MIUI refused to start :vision) still leaves the connection registered,
 * and every bind passed a new Executor, so the next bind failed Android's check and crashed.
 */
class VisionClientTest {
    private fun refusingContext(): Context = mock(Context::class.java).also {
        `when`(it.bindService(any(Intent::class.java), anyInt(), any(Executor::class.java), any(ServiceConnection::class.java)))
            .thenReturn(false)
    }

    @Test fun aRefusedBindIsReleasedAndRetriedWithTheSameExecutor() {
        val context = refusingContext()
        val client = VisionClient(context, mock(Handler::class.java))
        client.bind()
        assertFalse(client.isBound)
        client.bind()

        val executors = ArgumentCaptor.forClass(Executor::class.java)
        val connections = ArgumentCaptor.forClass(ServiceConnection::class.java)
        verify(context, times(2)).bindService(any(Intent::class.java), anyInt(), executors.capture(), connections.capture())
        assertSame(executors.allValues[0], executors.allValues[1])
        // Android keeps a refused binding registered until it is unbound.
        verify(context, times(2)).unbindService(connections.allValues[0])
    }
}
