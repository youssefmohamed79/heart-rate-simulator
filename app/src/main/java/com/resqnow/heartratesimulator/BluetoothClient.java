package com.resqnow.heartratesimulator;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Small, lifecycle-friendly RFCOMM client. All connection work is off the UI thread. */
public final class BluetoothClient {
    public static final UUID SERVICE_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public interface Listener {
        void onConnecting(String deviceName);
        void onConnected(String deviceName);
        void onDisconnected();
        void onError(String message);
        void onMessageSent();
    }

    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BluetoothSocket socket;
    private OutputStream output;
    private Thread connectionThread;
    private final Object writeLock = new Object();

    public BluetoothClient(BluetoothAdapter adapter, Listener listener) {
        this.adapter = adapter;
        this.listener = listener;
    }

    public void connect(final BluetoothDevice device) {
        disconnect();
        connectionThread = new Thread(() -> {
            notifyConnecting(device.getName() == null ? device.getAddress() : device.getName());
            BluetoothSocket localSocket = null;
            try {
                if (adapter.isDiscovering()) adapter.cancelDiscovery();
                localSocket = device.createRfcommSocketToServiceRecord(SERVICE_UUID);
                localSocket.connect();
                synchronized (writeLock) {
                    socket = localSocket;
                    output = localSocket.getOutputStream();
                }
                notifyConnected(device.getName() == null ? device.getAddress() : device.getName());
            } catch (IOException | SecurityException e) {
                closeQuietly(localSocket);
                notifyError("Connection failed: " + safeMessage(e));
            }
        }, "BluetoothConnect");
        connectionThread.start();
    }

    public boolean send(String message) {
        synchronized (writeLock) {
            if (output == null || socket == null || !socket.isConnected()) return false;
            try {
                output.write((message + "\n").getBytes(StandardCharsets.UTF_8));
                output.flush();
                mainHandler.post(listener::onMessageSent);
                return true;
            } catch (IOException e) {
                closeSocketLocked();
                notifyError("Transmission failed: " + safeMessage(e));
                return false;
            }
        }
    }

    public void disconnect() {
        synchronized (writeLock) { closeSocketLocked(); }
        Thread t = connectionThread;
        if (t != null && t != Thread.currentThread()) t.interrupt();
        connectionThread = null;
    }

    private void closeSocketLocked() {
        if (socket == null) return;
        closeQuietly(socket);
        socket = null;
        output = null;
        mainHandler.post(listener::onDisconnected);
    }

    private void notifyConnecting(String name) { mainHandler.post(() -> listener.onConnecting(name)); }
    private void notifyConnected(String name) { mainHandler.post(() -> listener.onConnected(name)); }
    private void notifyError(String error) { mainHandler.post(() -> listener.onError(error)); }
    private static String safeMessage(Exception e) { return e.getMessage() == null ? "unknown Bluetooth error" : e.getMessage(); }
    private static void closeQuietly(BluetoothSocket s) { try { s.close(); } catch (IOException ignored) { } }
}
