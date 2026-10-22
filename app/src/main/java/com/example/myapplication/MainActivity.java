package com.example.myapplication;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import android.util.Log;
import android.widget.*;

import java.util.ArrayList;

public class MainActivity extends AppCompatActivity {

    // Etiqueta que identifica los mensajes de esta clase en el Logcat
    private static final String TAG = "Comprobar";

    // Número que identifica la petición del permiso BLUETOOTH_CONNECT
    // (sirve para reconocer su respuesta en onRequestPermissionsResult)
    private static final int REQUEST_BLUETOOTH_CONNECT = 777;

    // Número que identifica la petición del permiso para buscar dispositivos
    private static final int REQUEST_BLUETOOTH_SCAN = 778;

    // Lanzador del aviso del sistema para pedir al usuario que encienda el Bluetooth
    // y recibir su respuesta (Permitir / Denegar)
    private ActivityResultLauncher<Intent> enableBtLauncher;

    // Indica si el Bluetooth está listo para usarse (encendido y con permiso)
    public static boolean bluetoothActive = false;

    // Lista donde se guardan los dispositivos Bluetooth encontrados en la búsqueda
    private ArrayList<BluetoothDevice> deviceList = new ArrayList<>();

    // Receptor que escucha los avisos del sistema durante la búsqueda de dispositivos
    private final BroadcastReceiver discoveryResult = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();

            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                // Se ha encontrado un dispositivo
                BluetoothDevice remoteDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String remoteDeviceName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME);
                int rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE);

                if (remoteDevice != null && !deviceList.contains(remoteDevice)) {
                    deviceList.add(remoteDevice);
                    Log.d(TAG, "Encontrado: " + remoteDeviceName
                            + " (" + remoteDevice.getAddress() + ")  RSSI " + rssi + " dBm");
                }

            } else if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                Log.d(TAG, "Búsqueda empezada");

            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                Log.d(TAG, "Búsqueda terminada: " + deviceList.size() + " dispositivos");
                statusLabel.setText("Encontrados: " + deviceList.size() + " dispositivos");
            }
        }
    };

    // Variables de la interfaz de usuario
    Button forButton;
    Button backButton;
    Button leftButton;
    Button rightButton;
    Button connectButton;
    Button disconnectButton;
    Button stopButton;
    TextView statusLabel;
    BluetoothAdapter bluetooth;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Enlazar las variables con los widgets del XML
        forButton = findViewById(R.id.forButton);
        backButton = findViewById(R.id.backButton);
        leftButton = findViewById(R.id.leftButton);
        rightButton = findViewById(R.id.rightButton);
        stopButton = findViewById(R.id.stopButton);
        connectButton = findViewById(R.id.connectButton);
        disconnectButton = findViewById(R.id.disconnectButton);

        statusLabel = findViewById(R.id.statusLabel);

        // Registrar el receptor para los avisos de la búsqueda Bluetooth
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);                 // dispositivo encontrado
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);    // empieza la búsqueda
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);   // termina la búsqueda
        registerReceiver(discoveryResult, filter);

        // ESTADO DEL BLUETOOTH
        bluetooth = BluetoothAdapter.getDefaultAdapter();
        setBluetoothActive(bluetooth != null && bluetooth.isEnabled());
        Log.d(TAG, "Al arrancar, bluetoothActive = " + bluetoothActive);
        Toast.makeText(this, "bluetoothActive = " + bluetoothActive, Toast.LENGTH_SHORT).show();

        // ACTIVAR BLUETOOTH
        enableBtLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        Log.d(TAG, "El usuario ha encendido el Bluetooth");
                        mostrarNombreBluetooth();
                    } else {
                        setBluetoothActive(false);
                        Log.w(TAG, "El usuario NO ha encendido el Bluetooth");
                        statusLabel.setText("User CANCELLED");
                    }
                }
        );

        // ACCIONES DE LOS BOTONES
        connectButton.setOnClickListener(v -> {
            Log.d(TAG, "connectButton pulsado");

            bluetooth = BluetoothAdapter.getDefaultAdapter();

            if (bluetooth == null) {
                Log.e(TAG, "El dispositivo no tiene Bluetooth");
                statusLabel.setText("Este dispositivo no tiene Bluetooth");
                return;
            }
            comprobarBluetooth();
        });

        disconnectButton.setOnClickListener(v -> {
            Log.d(TAG, "disconnectButton pulsado");
            statusLabel.setText("Disconnect pulsado");
        });

        forButton.setOnClickListener(v -> {
            Log.d(TAG, "forButton pulsado");
            statusLabel.setText("Forward pulsado");
        });

        backButton.setOnClickListener(v -> {
            Log.d(TAG, "backButton pulsado");
            statusLabel.setText("Back pulsado");
        });

        leftButton.setOnClickListener(v -> {
            Log.d(TAG, "leftButton pulsado");
            statusLabel.setText("Left pulsado");
        });

        rightButton.setOnClickListener(v -> {
            Log.d(TAG, "rightButton pulsado");
            statusLabel.setText("Right pulsado");
        });

        stopButton.setOnClickListener(v -> {
            Log.d(TAG, "stopButton pulsado");
            statusLabel.setText("Stop pulsado");
        });
    }

    // Se ejecuta cuando la pantalla se cierra definitivamente
    @SuppressLint("MissingPermission")
    @Override
    protected void onDestroy() {
        super.onDestroy();

        // 1. Parar la búsqueda si sigue en marcha
        if (bluetooth != null && hasDiscoveryPermission() && bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        // 2. Dar de baja el receptor
        unregisterReceiver(discoveryResult);
        Log.d(TAG, "Receptor dado de baja");
    }

    private void comprobarBluetooth() {
        // En Android +12 tengo que comprobar el permiso
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Sin permiso BLUETOOTH_CONNECT, lo pido");
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                        REQUEST_BLUETOOTH_CONNECT);
                return;   // La respuesta llegará a onRequestPermissionsResult cuando el usuario conteste el aviso
            }
        }

        // Compruebo si está encendido
        if (bluetooth.isEnabled()) {
            Log.d(TAG, "Bluetooth encendido");
            mostrarNombreBluetooth();
        } else {
            setBluetoothActive(false);
            Log.d(TAG, "Bluetooth apagado, pido encenderlo");
            statusLabel.setText("Bluetooth NOT enabled");
            Intent enableBt = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
            enableBtLauncher.launch(enableBt);
        }
    }

    @SuppressLint("MissingPermission")
    // Con esto le indico al IDE que el permiso ya se comprueba antes de llegar aquí
    private void mostrarNombreBluetooth() {
        setBluetoothActive(true);
        String name = bluetooth.getName();
        Log.d(TAG, "Nombre del Bluetooth: " + name);
        statusLabel.setText("Bluetooth ENABLED: " + name);
        Toast.makeText(this, "Bluetooth ENABLED: " + name, Toast.LENGTH_SHORT).show();

        startDiscovery();
    }

    private void setBluetoothActive(boolean activo) {
        bluetoothActive = activo;
        Log.d(TAG, "bluetoothActive = " + activo);
    }

    // ¿Tengo permiso para buscar dispositivos?
    private boolean hasDiscoveryPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12 o superior: BLUETOOTH_SCAN
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return false;
    }

    // Pide al usuario el permiso para buscar dispositivos
    private void requestDiscoveryPermission() {
        Log.d(TAG, "Sin permiso BLUETOOTH_SCAN, lo pido");
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.BLUETOOTH_SCAN},
                REQUEST_BLUETOOTH_SCAN);
    }

    // Empieza la búsqueda de dispositivos Bluetooth cercanos
    @SuppressLint("MissingPermission")
    private void startDiscovery() {
        // 1. ¿Tengo permiso para buscar? Si no, lo pido y paro aquí
        if (!hasDiscoveryPermission()) {
            requestDiscoveryPermission();
            return;   // La respuesta llegará a onRequestPermissionsResult
        }

        // 2. Vaciar la lista de una búsqueda anterior
        deviceList.clear();

        // 3. Si ya estaba buscando, cancelar para empezar de cero
        if (bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        // 4. Empezar la búsqueda
        boolean ok = bluetooth.startDiscovery();
        Log.d(TAG, "Búsqueda iniciada: " + ok);

        if (ok) {
            statusLabel.setText("Buscando dispositivos...");
        } else {
            Toast.makeText(this, "Could not start discovery", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQUEST_BLUETOOTH_CONNECT && Build.VERSION.SDK_INT >=
                Build.VERSION_CODES.S) {

            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso BLUETOOTH_CONNECT concedido");
                comprobarBluetooth();
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_CONNECT denegado");
                statusLabel.setText("Permiso BLUETOOTH_CONNECT denegado");
                Toast.makeText(this, "Permiso BLUETOOTH_CONNECT denegado", Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQUEST_BLUETOOTH_SCAN) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso BLUETOOTH_SCAN concedido");
                startDiscovery();   // ahora sí: volver a intentar la búsqueda
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_SCAN denegado");
                statusLabel.setText("Permiso de búsqueda denegado");
            }
        }
    }
}