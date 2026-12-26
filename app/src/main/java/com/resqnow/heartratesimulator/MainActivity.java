package com.resqnow.heartratesimulator;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.ScaleAnimation;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public class MainActivity extends AppCompatActivity {
    private static final int REQUEST_BLUETOOTH_PERMISSIONS = 41;
    private static final int REQUEST_ENABLE_BLUETOOTH = 42;
    private static final int MIN_BPM = 40;
    private static final int MAX_BPM = 200;

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothClient client;
    private MockBluetoothClient mockClient;
    private boolean mockMode;
    private int bpm = 80;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingUpdate;
    private TextView bpmText, statusText, connectionText, transmissionText;
    private Button connectButton, disconnectButton;

    private final ActivityResultLauncher<String[]> permissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                boolean granted = true;
                for (Boolean value : result.values()) granted &= Boolean.TRUE.equals(value);
                if (granted) showPairedDevices();
                else toast("Bluetooth permissions are needed to connect to ResQNow.");
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        bindViews();
        bluetoothAdapter = BluetoothAdapter.getDefaultAdapter();
        client = new BluetoothClient(bluetoothAdapter, new BluetoothClient.Listener() {
            @Override public void onConnecting(String deviceName) { connectionText.setText("Bluetooth: Connecting to " + deviceName + "…"); connectButton.setEnabled(false); }
            @Override public void onConnected(String deviceName) { connectionText.setText("Bluetooth: Connected to " + deviceName); connectButton.setVisibility(View.GONE); disconnectButton.setVisibility(View.VISIBLE); sendCurrentValue(); }
            @Override public void onDisconnected() { connectionText.setText("Bluetooth: Not connected"); connectButton.setVisibility(View.VISIBLE); connectButton.setEnabled(true); disconnectButton.setVisibility(View.GONE); transmissionText.setText("No data being transmitted"); }
            @Override public void onError(String message) { connectionText.setText("Bluetooth: Connection error"); connectButton.setVisibility(View.VISIBLE); connectButton.setEnabled(true); disconnectButton.setVisibility(View.GONE); toast(message); }
            @Override public void onMessageSent() { transmissionText.setText("Transmitting • last value sent now"); }
        });
        mockClient = new MockBluetoothClient(new MockBluetoothClient.Listener() {
            @Override public void onConnected() { mockMode = true; connectionText.setText("DEBUG Mock Bluetooth: Connected"); connectButton.setVisibility(View.GONE); disconnectButton.setVisibility(View.VISIBLE); sendCurrentValue(); }
            @Override public void onDisconnected() { if (mockMode) { connectionText.setText("DEBUG Mock Bluetooth: Not connected"); connectButton.setVisibility(View.VISIBLE); disconnectButton.setVisibility(View.GONE); } }
            @Override public void onError(String message) { mockMode = false; connectionText.setText("DEBUG Mock Bluetooth: Error"); toast(message); }
            @Override public void onMessageSent() { transmissionText.setText("DEBUG Mock: last value sent now"); }
        });
        setupHeartRateControl();
        connectButton.setOnClickListener(v -> beginConnection());
        disconnectButton.setOnClickListener(v -> { if (mockMode) { mockMode = false; mockClient.disconnect(); } else client.disconnect(); });
        findViewById(R.id.mockButton).setOnClickListener(v -> { mockMode = true; mockClient.connect(); connectionText.setText("DEBUG Mock Bluetooth: Connecting…"); });
        startPulseAnimation();
    }

    private void bindViews() {
        bpmText = findViewById(R.id.bpmText); statusText = findViewById(R.id.statusText);
        connectionText = findViewById(R.id.connectionText); transmissionText = findViewById(R.id.transmissionText);
        connectButton = findViewById(R.id.connectButton); disconnectButton = findViewById(R.id.disconnectButton);
    }

    private void setupHeartRateControl() {
        SeekBar seekBar = findViewById(R.id.heartRateSeekBar);
        seekBar.setProgress(bpm - MIN_BPM);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                bpm = Math.max(MIN_BPM, Math.min(MAX_BPM, MIN_BPM + progress));
                updateHeartRateDisplay();
                if (fromUser) scheduleThrottledSend();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) { }
            @Override public void onStopTrackingTouch(SeekBar bar) { cancelPending(); sendCurrentValue(); }
        });
        updateHeartRateDisplay();
    }

    private void updateHeartRateDisplay() {
        bpmText.setText(bpm + " BPM");
        if (bpm < 60) { statusText.setText("Low • demonstration status"); statusText.setTextColor(ContextCompat.getColor(this, R.color.orange)); }
        else if (bpm <= 120) { statusText.setText("Normal • demonstration status"); statusText.setTextColor(ContextCompat.getColor(this, R.color.green)); }
        else { statusText.setText("High • demonstration status"); statusText.setTextColor(ContextCompat.getColor(this, R.color.red)); }
    }

    private void scheduleThrottledSend() {
        cancelPending();
        pendingUpdate = this::sendCurrentValue;
        handler.postDelayed(pendingUpdate, 250);
    }
    private void cancelPending() { if (pendingUpdate != null) handler.removeCallbacks(pendingUpdate); pendingUpdate = null; }

    private void sendCurrentValue() {
        String message = "{\"type\":\"HEART_RATE\",\"bpm\":" + bpm + ",\"timestamp\":" + System.currentTimeMillis() + "}";
        boolean sent = mockMode ? mockClient.send(message) : client.send(message);
        if (sent) transmissionText.setText("Transmitting • sending " + bpm + " BPM");
    }

    private void beginConnection() {
        if (bluetoothAdapter == null) { toast("This device does not support Bluetooth."); return; }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !hasBluetoothPermissions()) {
            permissionLauncher.launch(new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}); return;
        }
        if (!bluetoothAdapter.isEnabled()) { startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BLUETOOTH); return; }
        showPairedDevices();
    }

    private void showPairedDevices() {
        try {
            Set<BluetoothDevice> bonded = bluetoothAdapter.getBondedDevices();
            List<BluetoothDevice> devices = new ArrayList<>(bonded);
            Collections.sort(devices, (a, b) -> String.valueOf(a.getName()).compareToIgnoreCase(String.valueOf(b.getName())));
            if (devices.isEmpty()) { new AlertDialog.Builder(this).setTitle("No paired devices").setMessage("Pair this phone with the ResQNow phone in Android Bluetooth settings first.").setPositiveButton("Open settings", (d, w) -> startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS))).setNegativeButton("Close", null).show(); return; }
            String[] labels = new String[devices.size()];
            for (int i = 0; i < devices.size(); i++) labels[i] = (devices.get(i).getName() == null ? "Unknown device" : devices.get(i).getName()) + "\n" + devices.get(i).getAddress();
            new AlertDialog.Builder(this).setTitle("Select ResQNow device").setItems(labels, (d, which) -> client.connect(devices.get(which))).setNegativeButton("Cancel", null).show();
        } catch (SecurityException e) { toast("Bluetooth permission was not granted."); }
    }

    private boolean hasBluetoothPermissions() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED && ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED);
    }

    private void startPulseAnimation() {
        View heart = findViewById(R.id.heartIcon);
        ScaleAnimation pulse = new ScaleAnimation(1f, 1.10f, 1f, 1.10f, Animation.RELATIVE_TO_SELF, .5f, Animation.RELATIVE_TO_SELF, .5f);
        pulse.setDuration(520); pulse.setRepeatMode(Animation.REVERSE); pulse.setRepeatCount(Animation.INFINITE); heart.startAnimation(pulse);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) { super.onActivityResult(requestCode, resultCode, data); if (requestCode == REQUEST_ENABLE_BLUETOOTH && bluetoothAdapter != null && bluetoothAdapter.isEnabled()) showPairedDevices(); }
    @Override protected void onDestroy() { cancelPending(); if (client != null) client.disconnect(); if (mockClient != null) mockClient.disconnect(); super.onDestroy(); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
}
