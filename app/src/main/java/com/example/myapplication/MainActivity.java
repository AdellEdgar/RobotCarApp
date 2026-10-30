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

/*
 * =====================================================================================
 *  MainActivity: pantalla principal de la app de control del robot.
 *
 *  Los métodos están ordenados según el recorrido que sigue la app al pulsar CONNECT:
 *
 *   Pulsar CONNECT  (listener del botón, en onCreate)
 *    └─ 1. comprobarBluetooth()
 *         ├─ ¿Permiso BLUETOOTH_CONNECT? No → se pide → onRequestPermissionsResult (777)
 *         │                                             └─ vuelve a comprobarBluetooth()
 *         └─ ¿Bluetooth encendido?
 *              ├─ Sí → 2. mostrarNombreBluetooth()
 *              └─ No → aviso de encenderlo → respuesta en enableBtLauncher (en onCreate)
 *                                             └─ si acepta → 2. mostrarNombreBluetooth()
 *
 *   2. mostrarNombreBluetooth()
 *    └─ 3. startDiscovery()
 *         ├─ ¿Permiso BLUETOOTH_SCAN? No → se pide → onRequestPermissionsResult (778)
 *         │                                          └─ vuelve a startDiscovery()
 *         └─ bluetooth.startDiscovery() → el sistema busca durante unos 12 segundos
 *
 *   4. discoveryResult.onReceive() → al terminar → 4 bis. mostrarListaDispositivos()
 *   4 bis. mostrarListaDispositivos() → ventana → el usuario elige → 5. connect(device)
 *   5. connect(device) → abre el socket y obtiene inputStream / outputStream
 *   6. Cruceta → forward / backward / left / right → mover() → enviar(velocidad + dirección)
 *      STOP → stop() → enviar("0")
 *      Selector de velocidad → enviar(velocidad), solo si el robot está en marcha
 *   7. DISCONNECT (y onDestroy) → disconnect() → para el robot y cierra el socket
 *
 *  Métodos que llama ANDROID (nunca se llaman a mano):
 *    onCreate, onDestroy, onRequestPermissionsResult, onReceive,
 *    las lambdas de los botones y la del enableBtLauncher.
 *
 *  Métodos que llamamos NOSOTROS:
 *    comprobarBluetooth, mostrarNombreBluetooth, startDiscovery,
 *    hasDiscoveryPermission, requestDiscoveryPermission, setBluetoothActive,
 *    mostrarListaDispositivos, conect, enviar, getVelocidad, mover, forward,
 *    backward, left, right, stop, disconnect.
 * =====================================================================================
 */

public class MainActivity extends AppCompatActivity {

    // =================================================================================
    //  CONSTANTES
    //  (private static final = pertenecen a la clase y su valor nunca cambia)
    // =================================================================================

    // Etiqueta que identifica los mensajes de esta clase en el Logcat.
    // Para ver solo estos mensajes, en el filtro del Logcat --> tag:Comprobar
    private static final String TAG = "Comprobar";

    // Números que identifican la petición del permiso en cuestión
    // Todas las respuestas llegan al método onRequestPermissionsResult
    // y este número es lo que permite saber de qué petición es cada respuesta.
    // El valor da igual, solo tiene que ser distinto para cada permiso.
    private static final int REQUEST_BLUETOOTH_CONNECT = 777;   // permiso para conectar / leer el nombre
    private static final int REQUEST_BLUETOOTH_SCAN = 778;      // Permiso para buscar dispositivos

    // UUID del perfil SPP (Serial Port Profile): identifica el "tipo de servicio" de los módulos
    // Bluetooth serie que usan los Arduino (HC-05, HC-06...). Es un valor estándar y fijo:
    // siempre es este mismo número para conectarse a un módulo serie.
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");


    // =================================================================================
    //  VARIABLES DE LA CLASE
    //  Se declaran aquí (fuera de los métodos) para poder usarlas desde cualquier método.
    // =================================================================================

    // --- Interfaz de usuario ---
    // Solo se declaran: valen null hasta que se enlazan con findViewById en onCreate.
    Button forButton;
    Button backButton;
    Button leftButton;
    Button rightButton;
    Button sideLeftButton;
    Button sideRightButton;
    Button stopButton;
    Button connectButton;
    Button disconnectButton;
    TextView statusLabel;      // texto de abajo donde se muestran los mensajes de estado
    RadioGroup speedGroup;     // selector de velocidad (1, 2 o 3)

    // --- Bluetooth ---
    // Representa el Bluetooth físico de ESTE móvil (no el de otros dispositivos).
    BluetoothAdapter bluetooth;

    // true si el Bluetooth está listo para usarse (encendido y con permiso).
    // public static: se puede consultar desde otras clases como MainActivity.bluetoothActive
    public static boolean bluetoothActive = false;

    // Lista donde se guardan los dispositivos encontrados en la búsqueda.
    // ArrayList = lista que crece sola; <BluetoothDevice> = solo admite dispositivos Bluetooth.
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

    /*
     * onCreate: lo llama Android UNA vez, al abrir la pantalla.
     * Aquí se prepara todo: se carga el diseño, se enlazan los botones,
     * se registra el receptor, se prepara el lanzador y se asignan las acciones.
     *
     * @Override indica que estamos "rellenando" un método que ya existe en AppCompatActivity.
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // super.onCreate: deja que Android haga primero su parte del arranque. Siempre la primera línea.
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
        // Tiene que ir SIEMPRE después de setContentView; antes, la pantalla aún no está cargada.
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
        // Durante una búsqueda, el sistema lanza AVISOS (broadcasts). Un IntentFilter es
        // la lista de avisos que queremos escuchar; registerReceiver conecta nuestro
        // receptor (discoveryResult) con esa lista. Desde aquí, cada vez que llegue uno
        // de estos avisos, Android ejecutará discoveryResult.onReceive().
        // Se registra UNA sola vez (aquí) y se da de baja en onDestroy.
        IntentFilter filter = new IntentFilter();
        filter.addAction(BluetoothDevice.ACTION_FOUND);                 // dispositivo encontrado
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED);    // empieza la búsqueda
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);   // termina la búsqueda
        registerReceiver(discoveryResult, filter);



        // ----- 3. Estado inicial del Bluetooth -----
        // getDefaultAdapter() devuelve el Bluetooth del móvil, o null si no tiene.
        // (Sale tachado porque está obsoleto desde Android 12, pero funciona.)
        bluetooth = BluetoothAdapter.getDefaultAdapter();
        // true solo si el móvil tiene Bluetooth Y está encendido. isEnabled() no necesita permiso.
        setBluetoothActive(bluetooth != null && bluetooth.isEnabled());
        Toast.makeText(this, "bluetoothActive = " + bluetoothActive, Toast.LENGTH_SHORT).show();



        // ----- 4. Preparar el lanzador para pedir que se encienda el Bluetooth -----
        // Se prepara AQUÍ, en onCreate, porque Android exige que los lanzadores estén
        // registrados antes de mostrar la pantalla (registrarlo al pulsar un botón cierra la app).
        // Más tarde, comprobarBluetooth() lo usará con enableBtLauncher.launch(...).
        //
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
        // setOnClickListener le dice a un botón qué hacer al pulsarlo.
        // "v -> { ... }" es una lambda: el código entre llaves se ejecuta en cada pulsación
        // (lo llama Android). La "v" es el botón pulsado; no la usamos, pero tiene que estar.

        // CONNECT: punto de partida de todo el recorrido Bluetooth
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

            // Solo se envía si el robot está en marcha. Si está parado, enviar la velocidad
            // lo pondría en movimiento; en ese caso se aplicará al pulsar una dirección.
            if (enMovimiento && enviar(velocidad)) {
                statusLabel.setText("Robot: " + ultimoMovimiento + " (velocidad " + velocidad + ")");
            }
        });
    }



    // =================================================================================
    //  PASO 1: COMPROBAR PERMISO Y ESTADO DEL BLUETOOTH
    // =================================================================================

    /*
     * Lo llaman: el botón CONNECT y onRequestPermissionsResult (al conceder BLUETOOTH_CONNECT).
     *
     * 1. Comprueba que tenemos el permiso BLUETOOTH_CONNECT (Android 12+). Si no, lo pide.
     * 2. Comprueba si el Bluetooth está encendido. Si no, pide al usuario que lo encienda.
     *
     * El permiso se comprueba ANTES que el estado porque, en Android 12, lanzar el aviso
     * de encender el Bluetooth también necesita BLUETOOTH_CONNECT (sin él, la app se cierra).
     */
    private void comprobarBluetooth() {
        // 1. Permiso BLUETOOTH_CONNECT (solo existe en Android 12 o superior)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Sin permiso BLUETOOTH_CONNECT, lo pido");
                // Muestra el aviso "Dispositivos cercanos". NO espera a la respuesta:
                // el código sigue y la respuesta llegará más tarde a onRequestPermissionsResult.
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

            // Un INTENT es un mensaje para pedir que se haga algo: abrir otra pantalla,
            // otra app o una pantalla del sistema. Una app no puede encender el Bluetooth
            // por su cuenta, así que le pide al sistema que pregunte al usuario.
            Intent enableBt = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);

            // Muestra el aviso "¿Activar el Bluetooth?". La respuesta llegará
            // al bloque "result -> {...}" del enableBtLauncher (en onCreate).
            enableBtLauncher.launch(enableBt);
        }
    }



    // =================================================================================
    //  PASO 2: BLUETOOTH LISTO
    // =================================================================================

    /*
     * Lo llaman: comprobarBluetooth() (si ya estaba encendido) y el enableBtLauncher
     * (si el usuario lo acaba de encender). Al llegar aquí el Bluetooth está encendido
     * y tenemos permiso, así que se puede leer su nombre y empezar a buscar.
     *
     * @SuppressLint("MissingPermission"): getName() necesita permiso, y como se comprueba
     * en otro método, Android Studio no lo ve y lo subrayaría en rojo. Esta anotación
     * solo quita ese aviso del editor; no cambia nada en la app.
     */
    @SuppressLint("MissingPermission")
    private void mostrarNombreBluetooth() {
        setBluetoothActive(true);

        String name = bluetooth.getName();   // nombre del Bluetooth de este móvil
        Log.d(TAG, "Nombre del Bluetooth: " + name);
        statusLabel.setText("Bluetooth ENABLED: " + name);
        // Toast: mensaje flotante que aparece unos segundos abajo. Sin .show() no se ve.
        Toast.makeText(this, "Bluetooth ENABLED: " + name, Toast.LENGTH_SHORT).show();

        startDiscovery();   // → paso 3
    }



    // =================================================================================
    //  PASO 3: BUSCAR DISPOSITIVOS CERCANOS
    // =================================================================================

    /*
     * Lo llaman: mostrarNombreBluetooth() y onRequestPermissionsResult (al conceder BLUETOOTH_SCAN).
     *
     * Arranca la búsqueda de dispositivos. OJO: bluetooth.startDiscovery() NO devuelve los
     * dispositivos; solo pone en marcha la búsqueda (unos 12 segundos, en segundo plano).
     * Los resultados llegarán uno a uno al receptor discoveryResult (paso 4).
     */
    @SuppressLint("MissingPermission")
    private void startDiscovery() {
        // 1. ¿Tengo permiso para buscar? Si no, lo pido y paro aquí
        if (!hasDiscoveryPermission()) {
            requestDiscoveryPermission();
            return;   // se continuará desde onRequestPermissionsResult
        }

        // 2. Vaciar la lista de una búsqueda anterior
        deviceList.clear();

        // 3. Si ya estaba buscando, cancelar para empezar de cero
        if (bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        // 4. Empezar la búsqueda. Devuelve true si ha EMPEZADO (no si ha encontrado algo).
        boolean ok = bluetooth.startDiscovery();
        Log.d(TAG, "Búsqueda iniciada: " + ok);

        if (ok) {
            statusLabel.setText("Buscando dispositivos...");
        } else {
            Toast.makeText(this, "Could not start discovery", Toast.LENGTH_SHORT).show();
        }
    }

    /*
     * ¿Tenemos el permiso BLUETOOTH_SCAN (buscar dispositivos)?
     * Devuelve true o false (por eso es boolean y no void).
     * Lo llaman: startDiscovery() y onDestroy().
     */
    private boolean hasDiscoveryPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android 12 o superior: BLUETOOTH_SCAN
            return ActivityCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return false;   // la app solo está preparada para Android 12 o superior
    }

    /*
     * Pide al usuario el permiso BLUETOOTH_SCAN.
     * Normalmente NO aparece ningún aviso: como el usuario ya aceptó "Dispositivos cercanos"
     * (el grupo de BLUETOOTH_CONNECT), Android lo concede directamente. Pero hay que pedirlo igual.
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
     * con intent.getAction(). (Los avisos de empezar/terminar no traen ningún dispositivo.)
     *
     * Se escribe con "new BroadcastReceiver() {...}" y no con una lambda porque
     * BroadcastReceiver es una clase, no una interfaz de un solo método.
     */
    private final BroadcastReceiver discoveryResult = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // ¿Qué aviso ha llegado?
            String action = intent.getAction();

            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                // --- Se ha encontrado un dispositivo ---
                // El aviso trae los datos como "extras" dentro del Intent:
                // el dispositivo (para conectarse luego), su nombre y la intensidad de la señal.
                BluetoothDevice remoteDevice = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                String remoteDeviceName = intent.getStringExtra(BluetoothDevice.EXTRA_NAME);   // puede ser null
                // RSSI: intensidad de la señal en dBm. Siempre negativa; cuanto más cerca de 0,
                // más cerca está el dispositivo (≈ -40 muy cerca, ≈ -90 lejos).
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
     *
     * @SuppressLint: getName() necesita permiso, que ya se comprobó antes de buscar.
     */
    @SuppressLint("MissingPermission")
    private void mostrarListaDispositivos() {
        // Si no se ha encontrado nada, avisar y terminar
        if (deviceList.isEmpty()) {
            statusLabel.setText("No se ha encontrado ningún dispositivo");
            return;
        }

        // 1. Preparar los textos de la lista: el nombre de cada dispositivo,
        //    o su MAC si no tiene nombre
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

        // 2. Crear y mostrar la ventana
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
     * Abre la conexión Bluetooth con el dispositivo que el usuario ha elegido
     * en la ventana de mostrarListaDispositivos().
     *
     * Al conectarse se obtienen dos "flujos":
     *   outputStream → para ENVIAR datos al robot
     *   inputStream  → para RECIBIR datos del robot
     */
    @SuppressLint("MissingPermission")
    protected void connect(BluetoothDevice device) {
        // Parar la búsqueda antes de conectar: si sigue en marcha, la conexión es lenta o falla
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

    /*
     * Envía una orden al robot a través del socket Bluetooth.
     * Recibe la letra o número de la orden ("w", "0"...) y le añade el "\n" del final,
     * que es lo que el robot usa para saber que la orden ha terminado.
     */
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

            // Colocar los bytes en el socket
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

    /*
     * Cierra la conexión con el robot. Lo llaman el botón DISCONNECT y onDestroy.
     * Antes de cerrar, para el robot: si no, seguiría moviéndose sin que nadie pueda pararlo.
     */
    private void disconnect() {
        // Si no hay conexión, no hay nada que cerrar
        if (btSocket == null) {
            statusLabel.setText("No hay ninguna conexión");
            return;
        }

        // 1. Parar el robot (velocidad 0) mientras todavía estamos conectados
        enviar("0");

        // 2. Cerrar el socket. Al cerrarlo se cierran también inputStream y outputStream.
        try {
            btSocket.close();
            Log.d(TAG, "Desconectado del robot");
        } catch (IOException e) {
            Log.e(TAG, "ERROR al desconectar", e);
        }

        // 3. Dejar todo como al principio
        btSocket = null;
        inputStream = null;
        outputStream = null;
        enMovimiento = false;

        statusLabel.setText("Desconectado");
    }


    // =================================================================================
    //  RESPUESTAS A LAS PETICIONES DE PERMISOS
    // =================================================================================

    /*
     * Lo llama Android cuando el usuario contesta CUALQUIER aviso de permiso
     * (o cuando Android lo concede/deniega directamente sin mostrar aviso).
     *
     *   requestCode  → el número de la petición (777 o 778): dice de qué permiso es la respuesta
     *   grantResults → el resultado de cada permiso pedido; como pedimos uno, miramos [0]
     *
     * Si se concede, se continúa por donde se había quedado el recorrido.
     * (Puede salir tachado: hay una forma más nueva de pedir permisos, pero esta funciona.)
     */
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
                comprobarBluetooth();   // volver al paso 1, ahora con permiso
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_CONNECT denegado");
                statusLabel.setText("Permiso BLUETOOTH_CONNECT denegado");
                Toast.makeText(this, "Permiso BLUETOOTH_CONNECT denegado", Toast.LENGTH_LONG).show();
            }

        } else if (requestCode == REQUEST_BLUETOOTH_SCAN) {
            // --- Respuesta al permiso BLUETOOTH_SCAN (pedido en startDiscovery) ---
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Log.d(TAG, "Permiso BLUETOOTH_SCAN concedido");
                startDiscovery();   // volver al paso 3, ahora con permiso
            } else {
                Log.w(TAG, "Permiso BLUETOOTH_SCAN denegado");
                statusLabel.setText("Permiso de búsqueda denegado");
            }
        }
    }



    // =================================================================================
    //  MÉTODOS AUXILIARES
    // =================================================================================

    /*
     * Cambia bluetoothActive y lo deja registrado en el Logcat.
     * Así cada cambio queda a la vista sin tener que acordarse de poner el Log cada vez.
     */
    private void setBluetoothActive(boolean activo) {
        bluetoothActive = activo;
        Log.d(TAG, "bluetoothActive = " + activo);
    }



    // =================================================================================
    //  CIERRE DE LA PANTALLA
    // =================================================================================

    /*
     * onDestroy: lo llama Android cuando la pantalla se cierra definitivamente
     * (al salir con "Atrás", y también al girar el móvil, porque Android la destruye
     * y la vuelve a crear). Es la pareja de onCreate:
     * lo que se registra en onCreate se da de baja aquí.
     */
    @SuppressLint("MissingPermission")
    @Override
    protected void onDestroy() {
        super.onDestroy();

        // 0. Cerrar la conexión con el robot si la hay (también lo para)
        if (btSocket != null) {
            disconnect();
        }

        // 1. Parar la búsqueda si sigue en marcha. La búsqueda la hace el sistema, no la app:
        //    si no se cancela, seguiría gastando batería después de cerrar.
        //    Se comprueba el permiso antes porque, sin él, cancelDiscovery() cerraría la app.
        if (bluetooth != null && hasDiscoveryPermission() && bluetooth.isDiscovering()) {
            bluetooth.cancelDiscovery();
        }

        // 2. Dar de baja el receptor registrado en onCreate (si no, Android avisa de una
        //    fuga de memoria con "has leaked IntentReceiver" en el Logcat).
        unregisterReceiver(discoveryResult);
        Log.d(TAG, "Receptor dado de baja");
    }
}