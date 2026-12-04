package com.example.myapplication;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.*;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.UUID;

public class MainActivity extends AppCompatActivity {

    // =================================================================================
    //  CONSTANTES
    // =================================================================================

    // En el filtro del Logcat --> tag:Comprobar
    private static final String TAG = "Comprobar";
    // Números que identifican la petición del permiso en cuestión
    private static final int REQUEST_BLUETOOTH_CONNECT = 777;
    private static final int REQUEST_BLUETOOTH_SCAN = 778;

    // UUID del perfil SPP (Serial Port Profile): identifica el "tipo de servicio" de los módulos
    // Bluetooth serie que usan los Arduino (HC-05, HC-06...). Es un valor estándar y fijo:
    // siempre es este mismo número para conectarse a un módulo serie.
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    // =================================================================================
    //  VARIABLES DE LA CLASE
    // =================================================================================
    Button forButton;
    Button backButton;
    Button leftButton;
    Button rightButton;
    Button sideLeftButton;
    Button sideRightButton;
    Button stopButton;
    Button connectButton;
    Button disconnectButton;
    TextView statusLabel;
    RadioGroup speedGroup;


    // Representa el Bluetooth físico de ESTE móvil
    BluetoothAdapter bluetooth;

    // true si el Bluetooth está listo para usarse (encendido y con permiso).
    public static boolean bluetoothActive = false;

    // Lista donde se guardan los dispositivos encontrados en la búsqueda.
    // Se crea vacía desde el principio para que nunca valga null.
    private ArrayList<BluetoothDevice> deviceList = new ArrayList<>();

    // Lanzador para mostrar el aviso del sistema "¿Activar el Bluetooth?" y recibir
    // la respuesta del usuario. Se declara aquí y se prepara (registra) en onCreate.
    private ActivityResultLauncher<Intent> enableBtLauncher;

    // Canal de comunicación con el robot. Se crea al conectarse (en connect).
    private BluetoothSocket btSocket;

    // Flujo para RECIBIR datos del robot (lo que el robot nos envía).
    private InputStream inputStream;

    // Flujo para ENVIAR datos al robot (las órdenes: "w\n", "s\n"...).
    private OutputStream outputStream;

    // true mientras el robot se está moviendo (se pone a false al pulsar STOP)
    private boolean enMovimiento = false;

    // Descripción del último movimiento ("adelante", "izquierda"...), para el mensaje de estado
    private String ultimoMovimiento = "";


    // =================================================================================
    //  ARRANQUE DE LA PANTALLA
    // =================================================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // La app se dibuja de borde a borde (también detrás de las barras del sistema).
        EdgeToEdge.enable(this);

        // Carga el diseño de activity_main.xml. A partir de aquí ya existen los botones.
        setContentView(R.layout.activity_main);

        // Añade un margen interior para que el contenido no quede tapado por la barra de
        // estado (arriba) y la de navegación (abajo). R.id.main es el ConstraintLayout raíz.
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // ----- 1. Enlazar las variables con los elementos del XML -----
        // findViewById busca en la pantalla el elemento con ese ID (android:id="@+id/...").
        forButton        = findViewById(R.id.forButton);
        backButton       = findViewById(R.id.backButton);
        leftButton       = findViewById(R.id.leftButton);
        rightButton      = findViewById(R.id.rightButton);
        sideLeftButton   = findViewById(R.id.sideLeftButton);
        sideRightButton  = findViewById(R.id.sideRightButton);
        stopButton       = findViewById(R.id.stopButton);
        connectButton    = findViewById(R.id.connectButton);
        disconnectButton = findViewById(R.id.disconnectButton);
        statusLabel      = findViewById(R.id.statusLabel);
        speedGroup       = findViewById(R.id.speedGroup);

        // ----- 2. Registrar el receptor de la búsqueda Bluetooth -----
        // cada vez que llegue uno de estos avisos, Android ejecutará discoveryResult.onReceive().
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);                 // dispositivo encontrado
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);    // empieza la búsqueda
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);   // termina la búsqueda
        registerReceiver(discoveryResult, filter);

        // ----- 3. Estado inicial del Bluetooth -----
        bluetooth = BluetoothAdapter.getDefaultAdapter();
        // true solo si el móvil tiene Bluetooth Y está encendido. isEnabled() no necesita permiso.
        setBluetoothActive(bluetooth != null && bluetooth.isEnabled());
        Toast.makeText(this, "bluetoothActive = " + bluetoothActive, Toast.LENGTH_SHORT).show();

        // ----- 4. Preparar el lanzador para pedir que se encienda el Bluetooth -----
        // Lo que va después de "result ->" NO se ejecuta ahora: es lo que se hará
        // cuando el usuario conteste al aviso (lo llama Android).
        enableBtLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) {
                        // El usuario pulsó "Permitir": el Bluetooth ya está encendido
                        Log.d(TAG, "El usuario ha encendido el Bluetooth");
                        mostrarNombreBluetooth();
                    } else {
                        // El usuario pulsó "Denegar"
                        setBluetoothActive(false);
                        Log.w(TAG, "El usuario NO ha encendido el Bluetooth");
                        statusLabel.setText("User CANCELLED");
                    }
                }
        );

        // ----- 5. Acciones de los botones -----
        connectButton.setOnClickListener(v -> {
            Log.d(TAG, "connectButton pulsado");
            bluetooth = BluetoothAdapter.getDefaultAdapter();
            // Si el móvil no tiene Bluetooth, no se puede seguir
            if (bluetooth == null) {
                Log.e(TAG, "El dispositivo no tiene Bluetooth");
                statusLabel.setText("Este dispositivo no tiene Bluetooth");
                return;
            }

            comprobarBluetooth();   // → paso 1 del recorrido
        });

        disconnectButton.setOnClickListener(v -> {
            Log.d(TAG, "disconnectButton pulsado");
            disconnect();
        });

        forButton.setOnClickListener(v -> {
            Log.d(TAG, "forButton pulsado");
            forward();
        });

        backButton.setOnClickListener(v -> {
            Log.d(TAG, "backButton pulsado");
            backward();
        });

        leftButton.setOnClickListener(v -> {
            Log.d(TAG, "leftButton pulsado");
            left();
        });

        rightButton.setOnClickListener(v -> {
            Log.d(TAG, "rightButton pulsado");
            right();
        });

        sideLeftButton.setOnClickListener(v -> {
            Log.d(TAG, "sideLeftButton pulsado");
            sideLeft();
        });

        sideRightButton.setOnClickListener(v -> {
            Log.d(TAG, "sideRightButton pulsado");
            sideRight();
        });

        stopButton.setOnClickListener(v -> {
            Log.d(TAG, "stopButton pulsado");
            stop();
        });

        // Al cambiar la velocidad en el selector
        speedGroup.setOnCheckedChangeListener((group, checkedId) -> {
            String velocidad = getVelocidad();
            Log.d(TAG, "Velocidad seleccionada: " + velocidad);

            if (enMovimiento && enviar(velocidad)) {
                statusLabel.setText("Robot: " + ultimoMovimiento + " (velocidad " + velocidad + ")");
            }
        });
    }


    // =================================================================================
    //  PASO 1: COMPROBAR PERMISO Y ESTADO DEL BLUETOOTH
    // =================================================================================
    /*
     * 1. Comprueba que tenemos el permiso BLUETOOTH_CONNECT. Si no, lo pide.
     * 2. Comprueba si el Bluetooth está encendido. Si no, pide al usuario que lo encienda.
     */
    private void comprobarBluetooth() {
        // 1. Permiso BLUETOOTH_CONNECT (solo existe en Android 12 o superior)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Sin permiso BLUETOOTH_CONNECT, lo pido");
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                        REQUEST_BLUETOOTH_CONNECT);
                return;   // paramos aquí; se continuará desde onRequestPermissionsResult
            }
        }

        // 2. ¿Está encendido? (se comprueba en TODAS las versiones de Android)
        if (bluetooth.isEnabled()) {
            Log.d(TAG, "Bluetooth encendido");
            mostrarNombreBluetooth();   // → paso 2
        } else {
            setBluetoothActive(false);
            Log.d(TAG, "Bluetooth apagado, pido encenderlo");
            statusLabel.setText("Bluetooth NOT enabled");

            Intent enableBt = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);

            enableBtLauncher.launch(enableBt);
        }
    }


    // =================================================================================
    //  PASO 2: BLUETOOTH LISTO
    // =================================================================================
    /*
     * Al llegar aquí el Bluetooth está encendido
     * y tenemos permiso, así que se puede leer su nombre y empezar a buscar.
     */
    @SuppressLint("MissingPermission")
    private void mostrarNombreBluetooth() {
        setBluetoothActive(true);

        String name = bluetooth.getName();
        Log.d(TAG, "Nombre del Bluetooth: " + name);
        statusLabel.setText("Bluetooth ENABLED: " + name);
        Toast.makeText(this, "Bluetooth ENABLED: " + name, Toast.LENGTH_SHORT).show();

        startDiscovery();
    }


    // =================================================================================
    //  PASO 3: BUSCAR DISPOSITIVOS CERCANOS
    // =================================================================================
    /*
     * Arranca la búsqueda de dispositivos. OJO: bluetooth.startDiscovery() NO devuelve los
     * dispositivos; solo pone en marcha la búsqueda (unos 12 segundos, en segundo plano).
     * Los resultados llegarán uno a uno al receptor discoveryResult (paso 4).
     */
    @SuppressLint("MissingPermission")
    private void startDiscovery() {
        if (!hasDiscoveryPermission()) {
            requestDiscoveryPermission();
            return;   // se continuará desde onRequestPermissionsResult
        }

        deviceList.clear();

        // Si ya estaba buscando, cancelar para empezar de cero
        if (bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        // Empezar la búsqueda. Devuelve true si ha EMPEZADO (no si ha encontrado algo).
        boolean ok = bluetooth.startDiscovery();
        Log.d(TAG, "Búsqueda iniciada: " + ok);

        if (ok) {
            statusLabel.setText("Buscando dispositivos...");
        } else {
            Toast.makeText(this, "Could not start discovery", Toast.LENGTH_SHORT).show();
        }
    }


    private boolean hasDiscoveryPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return false;   // la app solo está preparada para Android 12 o superior
    }

    /*
     * Pide al usuario el permiso BLUETOOTH_SCAN.
     * La respuesta llega a onRequestPermissionsResult con el número REQUEST_BLUETOOTH_SCAN.
     */
    private void requestDiscoveryPermission() {
        Log.d(TAG, "Sin permiso BLUETOOTH_SCAN, lo pido");
        ActivityCompat.requestPermissions(this,
                new String[]{Manifest.permission.BLUETOOTH_SCAN},
                REQUEST_BLUETOOTH_SCAN);
    }


    // =================================================================================
    //  PASO 4: RECIBIR LOS RESULTADOS DE LA BÚSQUEDA
    // =================================================================================
    /*
     * Un BroadcastReceiver ESCUCHA los avisos del sistema. Está registrado en onCreate
     * para tres avisos, y Android llama a onReceive() cada vez que llega uno:
     *
     *   ACTION_DISCOVERY_STARTED   → empieza la búsqueda         (1 vez)
     *   ACTION_FOUND               → se ha encontrado un dispositivo (1 vez por dispositivo)
     *   ACTION_DISCOVERY_FINISHED  → termina la búsqueda         (1 vez)
     *
     * Como los tres llegan al mismo onReceive, lo primero es mirar CUÁL ha llegado
     * con intent.getAction().
     *
     * Se escribe con "new BroadcastReceiver() {...}" y no con una lambda porque
     * BroadcastReceiver es una clase, no una interfaz de un solo método.
     */
    private final BroadcastReceiver discoveryResult = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();

            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                // --- Se ha encontrado un dispositivo ---
                // El aviso trae los datos como "extras" dentro del Intent: el dispositivo (para conectarse luego), su nombre y la intensidad de la señal.
                BluetoothDevice remoteDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String remoteDeviceName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME);   // puede ser null
                int rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE);

                // Guardarlo, sin repetir (un mismo dispositivo puede aparecer varias veces)
                if (remoteDevice != null && !deviceList.contains(remoteDevice)) {
                    deviceList.add(remoteDevice);
                    Log.d(TAG, "Encontrado: " + remoteDeviceName
                            + " (" + remoteDevice.getAddress() + ")  RSSI " + rssi + " dBm");
                }

            } else if (BluetoothAdapter.ACTION_DISCOVERY_STARTED.equals(action)) {
                // --- Empieza la búsqueda ---
                Log.d(TAG, "Búsqueda empezada");

            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                // --- Termina la búsqueda: la lista ya está completa ---
                Log.d(TAG, "Búsqueda terminada: " + deviceList.size() + " dispositivos");

                // Si no estamos conectados, que el usuario elija a qué dispositivo conectarse
                if (btSocket == null || !btSocket.isConnected()) {
                    mostrarListaDispositivos();
                }
            }
        }
    };


    // =================================================================================
    //  PASO 4 BIS: ELEGIR EL DISPOSITIVO
    // =================================================================================
    /*
     * Muestra una ventana con los dispositivos encontrados para que el usuario elija
     * a cuál conectarse. La llama el receptor cuando termina la búsqueda.
     */
    @SuppressLint("MissingPermission")
    private void mostrarListaDispositivos() {

        if (deviceList.isEmpty()) {
            statusLabel.setText("No se ha encontrado ningún dispositivo");
            return;
        }

        String[] nombres = new String[deviceList.size()];
        for (int i = 0; i < deviceList.size(); i++) {
            BluetoothDevice device = deviceList.get(i);
            String nombre = device.getName();
            if (nombre == null) {
                nombre = device.getAddress();
            }
            nombres[i] = nombre;
        }

        statusLabel.setText("Encontrados: " + deviceList.size() + " dispositivos");

        new AlertDialog.Builder(this)
                .setTitle("Elige un dispositivo")
                // Al tocar un elemento: "which" es su posición en la lista (0, 1, 2...)
                .setItems(nombres, (dialog, which) -> {
                    BluetoothDevice elegido = deviceList.get(which);
                    Log.d(TAG, "Dispositivo elegido: " + nombres[which]);
                    connect(elegido);
                })
                .setNegativeButton("Cancelar", null)   // null = solo cerrar la ventana
                .show();
    }


    // =================================================================================
    //  PASO 5: CONECTARSE AL ROBOT
    // =================================================================================
    /*
     * Al conectarse se obtienen dos "flujos":
     *   outputStream → para ENVIAR datos al robot
     *   inputStream  → para RECIBIR datos del robot
     */
    @SuppressLint("MissingPermission")
    protected void connect(BluetoothDevice device) {

        if (bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        try {
            // Crear el canal (socket) hacia el robot usando el servicio serie SPP
            btSocket = device.createRfcommSocketToServiceRecord(SPP_UUID);

            // Conectar. Esta línea se queda esperando hasta conectar o fallar
            btSocket.connect();
            Log.d(TAG, "Client connected");

            // Obtener los flujos para recibir y enviar datos
            inputStream = btSocket.getInputStream();
            outputStream = btSocket.getOutputStream();

            statusLabel.setText("Conectado con " + device.getName());

        } catch (Exception e) {
            // No se ha podido conectar (robot apagado, fuera de alcance, ocupado...)
            Log.e(TAG, "ERROR: connect", e);

            // Cerrar el socket a medio abrir y olvidarlo: no hay ninguna conexión
            try {
                if (btSocket != null) btSocket.close();
            } catch (IOException ignored) { }
            btSocket = null;

            statusLabel.setText("Error al conectar");
        }
    }


    // =================================================================================
    //  PASO 6: ENVIAR ÓRDENES AL ROBOT
    // =================================================================================
    private boolean enviar(String orden) {
        // Sin conexión no hay outputStream: avisar y no hacer nada
        if (outputStream == null) {
            Log.w(TAG, "No conectado: no se puede enviar " + orden);
            statusLabel.setText("No conectado al robot");
            return false;
        }

        try {
            // El socket envía bytes, no texto: getBytes() convierte "w\n" en bytes
            byte[] bytes = (orden + "\n").getBytes();

            outputStream.write(bytes);

            // Forzar el envío inmediato (sin esperar a acumular más datos)
            outputStream.flush();

            Log.d(TAG, "Enviado: " + orden);
            return true;

        } catch (IOException e) {
            // Por ejemplo, si se ha perdido la conexión con el robot
            Log.e(TAG, "ERROR al enviar " + orden, e);
            statusLabel.setText("Error al enviar");
            return false;
        }
    }

    /*
     * Devuelve la velocidad marcada en el selector: "1", "2" o "3".
     * getCheckedRadioButtonId() devuelve el ID del RadioButton que está marcado.
     */
    private String getVelocidad() {
        int marcado = speedGroup.getCheckedRadioButtonId();

        if (marcado == R.id.speed2) {
            return "2";
        } else if (marcado == R.id.speed3) {
            return "3";
        } else {
            return "1";   // speed1, o por si no hubiera ninguno marcado
        }
    }

    /*
     * Mueve el robot: envía primero la velocidad del selector y después la dirección.
     * Así el robot se mueve aunque antes se hubiera parado con STOP (velocidad 0).
     */
    private void mover(String direccion, String descripcion) {
        String velocidad = getVelocidad();

        if (enviar(velocidad) && enviar(direccion)) {
            enMovimiento = true;               // el robot está en marcha
            ultimoMovimiento = descripcion;    // y se recuerda hacia dónde va
            statusLabel.setText("Robot: " + descripcion + " (velocidad " + velocidad + ")");
        }
    }

    // Mueve el robot hacia delante
    public void forward() {
        mover("w", "adelante");
    }

    // Mueve el robot hacia atrás
    public void backward() {
        mover("s", "atrás");
    }

    // Gira el robot hacia la izquierda
    public void left() {
        mover("a", "izquierda");
    }

    // Gira el robot hacia la derecha
    public void right() {
        mover("d", "derecha");
    }

    // Mueve el robot de lado hacia la izquierda, sin girar
    public void sideLeft() { mover("q", "lateral izquierda"); }

    // Mueve el robot de lado hacia la derecha, sin girar
    public void sideRight() { mover("e", "lateral derecha"); }

    // Para el robot (velocidad 0)
    public void stop() {
        if (enviar("0")) {
            enMovimiento = false;              // el robot ya no se mueve
            statusLabel.setText("Robot: parado");
        }
    }


    // =================================================================================
    //  PASO 7: DESCONECTARSE DEL ROBOT
    // =================================================================================
    private void disconnect() {
        // Si no hay conexión, no hay nada que cerrar
        if (btSocket == null) {
            statusLabel.setText("No hay ninguna conexión");
            return;
        }

        enviar("0");

        try {
            btSocket.close();
            Log.d(TAG, "Desconectado del robot");
        } catch (IOException e) {
            Log.e(TAG, "ERROR al desconectar", e);
        }

        btSocket = null;
        inputStream = null;
        outputStream = null;
        enMovimiento = false;

        statusLabel.setText("Desconectado");
    }


    // =================================================================================
    //  RESPUESTAS A LAS PETICIONES DE PERMISOS
    // =================================================================================

    // grantResults → el resultado de cada permiso pedido; como pedimos uno, miramos [0]
    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);

        if (requestCode == REQUEST_BLUETOOTH_CONNECT
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // --- Respuesta al permiso BLUETOOTH_CONNECT (pedido en comprobarBluetooth) ---
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso BLUETOOTH_CONNECT concedido");
                comprobarBluetooth();
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_CONNECT denegado");
                statusLabel.setText("Permiso BLUETOOTH_CONNECT denegado");
                Toast.makeText(this, "Permiso BLUETOOTH_CONNECT denegado", Toast.LENGTH_LONG).show();
            }

        } else if (requestCode == REQUEST_BLUETOOTH_SCAN) {
            // --- Respuesta al permiso BLUETOOTH_SCAN (pedido en startDiscovery) ---
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso BLUETOOTH_SCAN concedido");
                startDiscovery();
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_SCAN denegado");
                statusLabel.setText("Permiso de búsqueda denegado");
            }
        }
    }

    private void setBluetoothActive(boolean activo) {
        bluetoothActive = activo;
        Log.d(TAG, "bluetoothActive = " + activo);
    }


    // =================================================================================
    //  CIERRE DE LA PANTALLA
    // =================================================================================
    @SuppressLint("MissingPermission")
    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (btSocket != null) {
            disconnect();
        }

        if (bluetooth != null && hasDiscoveryPermission() && bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        unregisterReceiver(discoveryResult);
        Log.d(TAG, "Receptor dado de baja");
    }
}