package com.resqnow.heartratesimulator;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Debug-only localhost transport. ResQNow's debug receiver should listen on port 8765. */
public final class MockBluetoothClient {
    public interface Listener { void onConnected(); void onDisconnected(); void onError(String message); void onMessageSent(); }
    private static final String TAG = "HRSim-Mock";
    private static final int PORT = 8765;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService sender = Executors.newSingleThreadExecutor(); // network writes go here
    private final Object lock = new Object();
    private Socket socket;
    private OutputStream output;

    public MockBluetoothClient(Listener listener) { this.listener = listener; }

    public void connect() {
        final Socket s = new Socket();
        synchronized (lock) { closeCurrent(); socket = s; }
        new Thread(() -> {
            try {
                s.connect(new InetSocketAddress("127.0.0.1", PORT), 3000);
                synchronized (lock) {
                    if (socket != s) return;          // cancelled meanwhile
                    output = s.getOutputStream();
                }
                Log.i(TAG, "Connected to 127.0.0.1:" + PORT);
                main.post(listener::onConnected);
                InputStream in = s.getInputStream();
                while (in.read() != -1) { /* wait here until ResQNow closes the connection */ }
                Log.i(TAG, "Receiver closed the connection");
                finish(s, null);
            } catch (IOException e) {
                Log.e(TAG, "Mock connection IOException: " + e, e);
                finish(s, "Mock error: " + e.getMessage());
            }
        }, "MockBluetoothClient").start();
    }

    public boolean send(String message) {
        final Socket s;
        final OutputStream out;
        synchronized (lock) { s = socket; out = output; }
        if (out == null) return false;
        sender.execute(() -> {                        // never write to a socket on the main thread
            try {
                out.write((message + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                main.post(listener::onMessageSent);
            } catch (IOException e) {
                Log.e(TAG, "Mock send IOException: " + e, e);
                finish(s, "Mock transmission failed: " + e.getMessage());
            }
        });
        return true;
    }

    public void disconnect() {
        synchronized (lock) { closeCurrent(); }
        main.post(listener::onDisconnected);
    }

    // Ends one connection, but only if it is still the current one.
    private void finish(Socket s, String error) {
        synchronized (lock) {
            if (socket != s) return;                  // we closed it ourselves, or a newer one exists
            closeCurrent();
        }
        if (error != null) main.post(() -> listener.onError(error));
        else main.post(listener::onDisconnected);
    }

    private void closeCurrent() {                     // call only while holding lock
        if (socket != null) try { socket.close(); } catch (IOException e) { Log.w(TAG, "Close: " + e); }
        socket = null;
        output = null;
    }
}
