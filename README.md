# My Application · Control de un robot Arduino por Bluetooth

App Android escrita en Java para la asignatura de **Redes y Móviles**. Permite controlar un robot Arduino por Bluetooth: busca los dispositivos cercanos, deja que el usuario elija a cuál conectarse y, una vez conectado, le envía órdenes de movimiento y de velocidad desde una cruceta de botones.

El proyecto sigue los Capítulos 3 a 6 del tutorial del curso. Todo el código está en `MainActivity.java`, ordenado según el recorrido que sigue la app y comentado método a método.

---

## Índice

1. [Requisitos](#requisitos)
2. [Estructura del proyecto](#estructura-del-proyecto)
3. [La interfaz](#la-interfaz)
4. [Permisos](#permisos)
5. [El recorrido completo](#el-recorrido-completo)
6. [Los Intents, explicados a fondo](#los-intents-explicados-a-fondo)
7. [El lanzador `enableBtLauncher`, explicado a fondo](#el-lanzador-enablebtlauncher-explicado-a-fondo)
8. [El receptor de la búsqueda](#el-receptor-de-la-búsqueda)
9. [La conexión con el robot](#la-conexión-con-el-robot)
10. [Las órdenes al robot y la velocidad](#las-órdenes-al-robot-y-la-velocidad)
11. [Ciclo de vida: `onCreate` y `onDestroy`](#ciclo-de-vida-oncreate-y-ondestroy)
12. [Cómo probarlo y leer el Logcat](#cómo-probarlo-y-leer-el-logcat)
13. [Diferencias con las diapositivas del curso](#diferencias-con-las-diapositivas-del-curso)
14. [Pendiente y posibles mejoras](#pendiente-y-posibles-mejoras)

---

## Requisitos

La app está pensada para móviles con **Android 12 (API 31) o superior**, porque usa los permisos de Bluetooth que aparecieron en esa versión. Se ha probado en un **OnePlus 7 Pro con Android 12**. Tiene que probarse en un móvil real: el emulador de Android Studio no tiene Bluetooth de verdad.

Para usarla de verdad hace falta el **robot encendido y cerca**, y que **nadie más esté conectado a él**: el módulo Bluetooth del robot solo admite una conexión a la vez. Sin el robot se puede probar todo lo demás: la búsqueda, la ventana de elegir dispositivo y los botones (que avisan de que no hay conexión).

---

## Estructura del proyecto

Los archivos que importan son tres. **`activity_main.xml`** (en `app/res/layout`) describe cómo se ve la pantalla: qué elementos hay y dónde están colocados. **`MainActivity.java`** (en `app/java/com.example.myapplication`) contiene toda la lógica: qué pasa al pulsar cada botón, cómo se maneja el Bluetooth y cómo se habla con el robot. Y **`AndroidManifest.xml`** (en `app/manifests`) es la "ficha" de la app para el sistema: qué pantallas tiene y qué permisos necesita.

La idea de fondo es que **el XML dice cómo se ve la pantalla y el Java dice qué hace**. Los dos se conectan a través de los IDs: cada elemento del XML tiene un `android:id`, y desde Java se localiza con `findViewById(R.id.nombreDelId)`. Por eso en el XML ningún botón tiene información sobre su acción: las acciones se asignan desde Java con `setOnClickListener`, dentro de `onCreate`.

---

## La interfaz

```text
   [◄ SIDE]   [FORWARD]   [SIDE ►]
      [LEFT]    [STOP]    [RIGHT]
               [BACKWARD]
      [CONNECT]          [DISCONNECT]
        Velocidad:  ● 1  ○ 2  ○ 3
              Robot Status
```

La pantalla tiene una **cruceta de control** con seis direcciones y STOP, dos botones de conexión (**CONNECT** y **DISCONNECT**), un **selector de velocidad** y un **texto de estado** (`statusLabel`) donde la app va mostrando mensajes al usuario.

Todo está colocado con un `ConstraintLayout`, siguiendo una idea sencilla: **solo el botón STOP está anclado directamente a la pantalla**, y todo lo demás cuelga de él. STOP está centrado en horizontal y situado arriba con un *bias* vertical y un margen superior. LEFT y RIGHT van a sus lados, FORWARD encima y BACKWARD debajo. Los dos botones de movimiento lateral van a ambos lados de FORWARD, igual que LEFT y RIGHT respecto a STOP. CONNECT y DISCONNECT van debajo de BACKWARD, alineados con LEFT y RIGHT, y debajo de ellos están el selector y el texto de estado. Así, si se mueve STOP, se mueve todo el bloque, y la interfaz mantiene su forma en cualquier tamaño de pantalla.

El selector de velocidad es un **`RadioGroup`** con tres `RadioButton` (1, 2 y 3). El `RadioGroup` se encarga de que solo pueda haber una opción marcada a la vez, y por dentro es un `LinearLayout` horizontal: sus botones no necesitan constraints porque los coloca él, uno detrás de otro. La velocidad 1 viene marcada por defecto.

---

## Permisos

### En el manifest

```xml
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>
<uses-permission android:name="android.permission.BLUETOOTH_SCAN"
    android:usesPermissionFlags="neverForLocation" />
<uses-permission android:name="android.permission.BLUETOOTH_ADVERTISE"/>
```

Desde Android 12, el Bluetooth usa tres permisos propios. `BLUETOOTH_CONNECT` permite conectarse a dispositivos, leer sus nombres y el del propio móvil, y pedir que se encienda el Bluetooth. `BLUETOOTH_SCAN` permite buscar dispositivos cercanos. `BLUETOOTH_ADVERTISE` permite que el propio móvil sea visible para otros; esta app no lo necesita, pero no hace daño tenerlo.

El atributo `neverForLocation` es una promesa a Android de que la app no usa la búsqueda para averiguar dónde está el usuario. Gracias a él, en Android 12 no hace falta pedir permiso de ubicación ni tener la ubicación activada para buscar dispositivos.

Los permisos antiguos (`BLUETOOTH`, `BLUETOOTH_ADMIN` y los de ubicación) no aparecen porque Android 12 ya no los usa: fueron sustituidos por los tres anteriores. Como consecuencia, la app no funcionaría en móviles con Android 11 o anterior.

### En tiempo de ejecución

`BLUETOOTH_CONNECT` y `BLUETOOTH_SCAN` son permisos "peligrosos". Esto significa que **declararlos en el manifest no basta**: además, el usuario tiene que aceptarlos en un aviso mientras usa la app. En el código, esto se hace en dos pasos: **comprobar** si ya está concedido, con `ActivityCompat.checkSelfPermission(...)`, y **pedirlo** si no lo está, con `ActivityCompat.requestPermissions(...)`.

Lo más importante de entender es que **pedir un permiso no espera a la respuesta**. `requestPermissions` muestra el aviso y el código sigue ejecutándose. La respuesta llega más tarde, cuando el usuario pulsa Permitir o No permitir, y Android la entrega a un método distinto: `onRequestPermissionsResult`. Por eso, después de pedir un permiso, el código hace `return` y "se queda esperando"; el recorrido continúa desde `onRequestPermissionsResult`.

Como ese método recibe las respuestas de **todos** los permisos que se pidan, cada petición lleva un número que la identifica: `REQUEST_BLUETOOTH_CONNECT = 777` y `REQUEST_BLUETOOTH_SCAN = 778`. Android devuelve ese número junto con la respuesta, y así sabemos a qué permiso corresponde. Es como el número de ticket de la charcutería.

El aviso que ve el usuario dice algo como *"¿Permitir que My Application busque, se conecte y determine la posición relativa de dispositivos cercanos?"*. Ese texto lo escribe Android, no la app, y describe el **grupo** "Dispositivos cercanos" completo. Por eso habla de buscar aunque en ese momento solo se esté pidiendo `BLUETOOTH_CONNECT`. Cuando después se pide `BLUETOOTH_SCAN`, normalmente ya no aparece ningún aviso: como el usuario aceptó el grupo, Android lo concede directamente. Aun así, hay que pedirlo en el código.

---

## El recorrido completo

Este es el esquema general, desde que se pulsa CONNECT hasta que se desconecta. Debajo se explica cada paso.

```text
Pulsar CONNECT
 └─ 1. comprobarBluetooth()
      ├─ ¿Permiso BLUETOOTH_CONNECT? No → se pide → onRequestPermissionsResult (777)
      │                                             └─ vuelve a comprobarBluetooth()
      └─ ¿Bluetooth encendido?
           ├─ Sí → 2. mostrarNombreBluetooth()
           └─ No → aviso "¿Activar el Bluetooth?" → respuesta en enableBtLauncher
                                                     └─ si acepta → 2. mostrarNombreBluetooth()

2. mostrarNombreBluetooth()
 └─ 3. startDiscovery()
      ├─ ¿Permiso BLUETOOTH_SCAN? No → se pide → onRequestPermissionsResult (778)
      │                                          └─ vuelve a startDiscovery()
      └─ bluetooth.startDiscovery() → el sistema busca unos 12 segundos

4. discoveryResult.onReceive()   (Android lo llama con cada aviso de la búsqueda)
      "empieza" → "encontrado" (uno por dispositivo) → "termina"
                                                          └─ 4 bis. mostrarListaDispositivos()

4 bis. mostrarListaDispositivos() → ventana "Elige un dispositivo"
      └─ el usuario toca uno → 5. connect(dispositivo)

5. connect() → abre el canal con el robot (socket) y obtiene los flujos de envío y recepción

6. Botones de la cruceta → forward / backward / left / right / sideLeft / sideRight
      └─ mover() → enviar(velocidad) + enviar(dirección)
   STOP → stop() → enviar("0")
   Selector de velocidad → enviar(velocidad), solo si el robot está en marcha

7. DISCONNECT (y onDestroy) → disconnect() → para el robot y cierra la conexión
```

Conviene distinguir dos tipos de métodos. Unos los **llama Android** cuando ocurre algo, y nunca se llaman a mano: `onCreate`, `onDestroy`, `onRequestPermissionsResult`, `onReceive`, el código de cada botón, el del selector de velocidad, el de la ventana de dispositivos y el del lanzador `enableBtLauncher`. Los otros los **llamamos nosotros** desde nuestro propio código: `comprobarBluetooth`, `mostrarNombreBluetooth`, `startDiscovery`, `hasDiscoveryPermission`, `requestDiscoveryPermission`, `mostrarListaDispositivos`, `connect`, `enviar`, `getVelocidad`, `mover`, los métodos de cada movimiento, `stop`, `disconnect` y `setBluetoothActive`.

### Punto de partida: el botón CONNECT

Todo empieza en el listener de CONNECT, definido en `onCreate`. Lo primero que hace es obtener el adaptador Bluetooth del móvil con `BluetoothAdapter.getDefaultAdapter()`. Un `BluetoothAdapter` representa el Bluetooth físico de **este** móvil. Si el resultado es `null`, el móvil no tiene Bluetooth y no se puede seguir: se muestra un mensaje y se termina. Si existe, se llama a `comprobarBluetooth()`.

### Paso 1: `comprobarBluetooth()`

Este método hace dos comprobaciones, en este orden.

Primero comprueba si la app tiene el permiso `BLUETOOTH_CONNECT`. Si no lo tiene, lo pide con `requestPermissions` usando el número 777 y termina con `return`. Cuando el usuario contesta, Android llama a `onRequestPermissionsResult`; si lo ha concedido, ese método vuelve a llamar a `comprobarBluetooth()`, que esta vez ya pasa la comprobación y sigue adelante.

Después comprueba si el Bluetooth está encendido con `bluetooth.isEnabled()`. Si lo está, pasa directamente a `mostrarNombreBluetooth()`. Si está apagado, crea un **Intent** con la acción `ACTION_REQUEST_ENABLE` y lo lanza con `enableBtLauncher.launch(...)`. Eso hace que aparezca el aviso del sistema "¿Activar el Bluetooth?". Cuando el usuario contesta, la respuesta llega al lanzador (explicado en detalle más abajo): si ha aceptado, se llama a `mostrarNombreBluetooth()`; si no, se muestra "User CANCELLED".

El permiso se comprueba **antes** que el estado por una razón concreta: en Android 12, lanzar el aviso de encender el Bluetooth también necesita `BLUETOOTH_CONNECT`. Si se intentara sin el permiso, la app se cerraría.

### Paso 2: `mostrarNombreBluetooth()`

Cuando se llega aquí, el Bluetooth está encendido y la app tiene permiso, así que todo está listo. El método marca `bluetoothActive` como `true`, lee el nombre del Bluetooth del móvil con `bluetooth.getName()` (por ejemplo, "OnePlus 7 Pro") y lo muestra en pantalla y en un `Toast`, que es el mensaje flotante que aparece unos segundos abajo. Por último, llama a `startDiscovery()` para empezar a buscar dispositivos.

A este método se llega por dos caminos: desde `comprobarBluetooth()`, si el Bluetooth ya estaba encendido, o desde el lanzador, si el usuario acaba de encenderlo. Por eso es útil tenerlo como método aparte: el código está escrito una sola vez y se usa desde los dos sitios.

### Paso 3: `startDiscovery()`

Este método arranca la búsqueda de dispositivos. Primero comprueba el permiso `BLUETOOTH_SCAN` con `hasDiscoveryPermission()`. Si no lo tiene, lo pide con `requestDiscoveryPermission()` (número 778) y termina; cuando llega la respuesta, `onRequestPermissionsResult` vuelve a llamar a `startDiscovery()`.

Con el permiso concedido, vacía la lista `deviceList` (para no mezclar resultados de una búsqueda anterior), cancela la búsqueda si ya había una en marcha y llama a `bluetooth.startDiscovery()`.

Es muy importante entender que `bluetooth.startDiscovery()` **no devuelve los dispositivos encontrados**. Solo pone en marcha la búsqueda, que la hace el sistema por su cuenta durante unos 12 segundos, y devuelve `true` si ha conseguido empezar. Los dispositivos van llegando después, uno a uno, al receptor del paso 4.

La búsqueda dura tanto por cómo funciona el Bluetooth clásico: el móvil no sabe en qué canal de radio está escuchando cada dispositivo, y los dispositivos solo escuchan unos instantes cada poco tiempo para ahorrar batería. El móvil tiene que repetir su pregunta por todos los canales hasta coincidir con cada uno, y la especificación de Bluetooth calcula unos 10 segundos para encontrarlos a todos. Después, el móvil pide el nombre a cada dispositivo por separado, y por eso algunos aparecen con el nombre `null`: el aviso de "encontrado" llegó antes que su nombre.

### Paso 4: el receptor `discoveryResult`

Mientras el sistema busca, va lanzando avisos, y el receptor `discoveryResult` los escucha. Android llama a su método `onReceive` cada vez que llega uno. Cuando llega el aviso de que la búsqueda ha terminado, y si no hay ya una conexión abierta, llama a `mostrarListaDispositivos()`. Se explica en detalle en [El receptor de la búsqueda](#el-receptor-de-la-búsqueda).

### Paso 4 bis: `mostrarListaDispositivos()`

La app **no se conecta a ningún robot fijo** escrito en el código: es el usuario quien elige el dispositivo. Este método muestra una ventana emergente (un **`AlertDialog`**) titulada "Elige un dispositivo", con un elemento por cada dispositivo encontrado. Se muestra su nombre o, si no lo tiene, su dirección MAC, para que nunca aparezca un elemento vacío. Si no se ha encontrado ningún dispositivo, en lugar de la ventana se muestra el mensaje "No se ha encontrado ningún dispositivo".

Para construir la ventana se prepara un array de textos, `nombres`, con un texto por dispositivo y **en el mismo orden** que `deviceList`. Así, cuando el usuario toca el elemento en la posición `which`, el dispositivo correspondiente es `deviceList.get(which)`, y se le pasa a `connect()`. La ventana tiene además un botón "Cancelar" que la cierra sin hacer nada.

El `AlertDialog` se construye con `AlertDialog.Builder`, pieza a pieza: `setTitle` para el título, `setItems` para la lista y lo que hay que hacer al tocar un elemento, `setNegativeButton` para el botón de cancelar y `show()` para mostrarla.

### Pasos 5 a 7

La conexión con el robot (paso 5), el envío de órdenes (paso 6) y la desconexión (paso 7) se explican en [La conexión con el robot](#la-conexión-con-el-robot) y en [Las órdenes al robot y la velocidad](#las-órdenes-al-robot-y-la-velocidad).

---

## Los Intents, explicados a fondo

### Qué es un Intent

Un **Intent** es un **mensaje** que se usa en Android para pedir que ocurra algo. Se puede imaginar como un sobre: por fuera lleva escrita una **acción** ("encender el Bluetooth", "abrir una pantalla", "se ha encontrado un dispositivo"...) y, opcionalmente, dentro lleva **datos adicionales**, que se llaman *extras*.

Los Intents son la forma en que se comunican entre sí las distintas partes de Android: tu app con el sistema, el sistema con tu app y unas apps con otras. Una app no puede, por ejemplo, encender el Bluetooth por su cuenta, pero sí puede **enviar un Intent pidiéndoselo al sistema**.

### Los tres sitios donde aparecen Intents en este proyecto

Aunque solo se escribe `new Intent(...)` una vez, en realidad los Intents aparecen en tres sitios del proyecto, y entenderlo ayuda a ver que todo funciona con el mismo mecanismo.

**1. Pedir que se encienda el Bluetooth (tu app → sistema).** En `comprobarBluetooth()`:

```java
Intent enableBt = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
enableBtLauncher.launch(enableBt);
```

Aquí se crea un sobre con la acción `ACTION_REQUEST_ENABLE`, que significa "pregunta al usuario si quiere encender el Bluetooth", y se envía al sistema. El sistema lo recibe, muestra su aviso y, si el usuario acepta, enciende el Bluetooth. **Tu código nunca enciende el Bluetooth**: lo hace Android. Desde Android 13, una app ni siquiera puede hacerlo directamente (`bluetooth.enable()` está obsoleto y ya no hace nada).

**2. Los avisos de la búsqueda (sistema → tu app).** Cada aviso que llega a `onReceive` durante la búsqueda **también es un Intent**, solo que esta vez lo envía el sistema y lo recibe tu app. Su acción dice qué ha pasado (`ACTION_FOUND`, `ACTION_DISCOVERY_STARTED` o `ACTION_DISCOVERY_FINISHED`), y los avisos de "dispositivo encontrado" llevan dentro *extras* con los datos: el dispositivo (`EXTRA_DEVICE`), su nombre (`EXTRA_NAME`) y la intensidad de su señal (`EXTRA_RSSI`). Por eso en `onReceive` se hace `intent.getAction()` para leer la acción, e `intent.getParcelableExtra(...)` o `intent.getStringExtra(...)` para sacar los datos.

**3. Abrir la app (sistema → tu app).** Cuando el usuario pulsa el icono de la app, el sistema envía un Intent con la acción `MAIN` y la categoría `LAUNCHER`. En el manifest, la `MainActivity` tiene un `<intent-filter>` con esas dos líneas, que significa "yo respondo a ese Intent". Por eso se abre esa pantalla y no otra.

### Intent e IntentFilter

Un **IntentFilter** es la otra cara del Intent: en lugar de enviar, sirve para declarar **qué Intents se quieren recibir**. En `onCreate` se crea uno con tres acciones (dispositivo encontrado, empieza la búsqueda y termina la búsqueda) y se registra junto con el receptor. Es como suscribirse solo a ciertos canales: de todos los avisos que lanza el sistema, al receptor solo le llegarán esos tres. El `<intent-filter>` del manifest es exactamente lo mismo, pero declarado en XML.

---

## El lanzador `enableBtLauncher`, explicado a fondo

### El problema que resuelve

Para encender el Bluetooth, la app tiene que mostrar un aviso del sistema y **enterarse de qué contestó el usuario**. El problema es que el aviso lo muestra otra parte de Android, fuera de la app, y la respuesta llega cuando el usuario quiera, segundos después. La app necesita un mecanismo para "dejar preparado" qué hacer cuando llegue esa respuesta. Ese mecanismo es el **lanzador** (`ActivityResultLauncher`).

### Cómo funciona: preparar, lanzar y recibir

El lanzador funciona en **tres momentos**, separados en el tiempo y en el código.

**Primer momento: prepararlo (en `onCreate`).**

```java
enableBtLauncher = registerForActivityResult(
        new ActivityResultContracts.StartActivityForResult(),
        result -> {
            if (result.getResultCode() == Activity.RESULT_OK) {
                mostrarNombreBluetooth();
            } else {
                statusLabel.setText("User CANCELLED");
            }
        }
);
```

`registerForActivityResult` recibe dos cosas. La primera es el **contrato**, `StartActivityForResult`, que dice qué tipo de operación se va a hacer: "lanzar un Intent que abre otra pantalla y traer de vuelta su resultado". La segunda es el bloque `result -> { ... }`, que dice **qué hacer cuando llegue el resultado**.

Lo esencial es que el bloque `result -> { ... }` **no se ejecuta en `onCreate`**. En `onCreate` solo se deja escrito, como quien deja preparado un buzón con instrucciones de qué hacer cuando llegue una carta. El código de dentro se ejecutará más tarde, cuando Android entregue la respuesta del usuario.

**Segundo momento: lanzarlo (en `comprobarBluetooth()`).**

```java
Intent enableBt = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
enableBtLauncher.launch(enableBt);
```

Cuando el Bluetooth está apagado, se crea el Intent y se le entrega al lanzador con `launch`. En ese momento aparece el aviso del sistema. Igual que con los permisos, `launch` **no espera**: el método `comprobarBluetooth()` termina enseguida, y la app queda a la espera de la respuesta.

**Tercer momento: recibir la respuesta (Android ejecuta el bloque preparado).**

Cuando el usuario pulsa Permitir o Denegar, Android ejecuta el bloque `result -> { ... }` que se dejó preparado en `onCreate`. Dentro, `result.getResultCode()` dice qué contestó el usuario: `Activity.RESULT_OK` si pulsó Permitir (y el Bluetooth ya está encendido), o `Activity.RESULT_CANCELED` si pulsó Denegar.

```text
onCreate                    comprobarBluetooth()            Android                      Bloque result -> {...}
────────                    ────────────────────            ───────                      ──────────────────────
registerForActivityResult
(se prepara el lanzador)
        ⋮
        ⋮                   enableBtLauncher.launch(...)
        ⋮                   (termina enseguida)  ────────►  muestra el aviso
        ⋮                                                    el usuario pulsa Permitir
        ⋮                                                    enciende el Bluetooth  ───►  RESULT_OK
        ⋮                                                                                 → mostrarNombreBluetooth()
```

### Por qué se prepara en `onCreate` y no al pulsar CONNECT

Android **exige** que los lanzadores se registren antes de que la pantalla se muestre, es decir, en `onCreate`. Si se intenta registrar al pulsar un botón, la app se cierra con un error (`IllegalStateException`).

El motivo es que, mientras el aviso está abierto, Android podría destruir la pantalla y volver a crearla (por ejemplo, si se gira el móvil). Al recrearla, vuelve a ejecutar `onCreate`, y como el lanzador se registra siempre ahí, el nuevo lanzador está preparado para recibir la respuesta pendiente. Si el lanzador solo existiera tras pulsar un botón, la respuesta no tendría dónde llegar.

Por la misma razón, `enableBtLauncher` es una **variable de la clase** y no una variable dentro de `onCreate`: se crea en `onCreate`, pero se usa en `comprobarBluetooth()`.

### Lanzador frente a permisos

Pedir encender el Bluetooth y pedir un permiso se parecen mucho (los dos preguntan algo al usuario y la respuesta llega después), pero en este proyecto usan dos sistemas distintos:

| | Permisos | Encender el Bluetooth |
| --- | --- | --- |
| Cómo se pide | `ActivityCompat.requestPermissions(...)` | `enableBtLauncher.launch(intent)` |
| Dónde llega la respuesta | `onRequestPermissionsResult`, un único método compartido por todas las peticiones | El bloque `result -> {...}` de su propio lanzador |
| ¿Necesita un número de petición? | Sí (777, 778), para saber de qué petición es cada respuesta | No, cada lanzador tiene su propia respuesta |
| Sistema | El clásico | El moderno |

El lanzador es la forma moderna, y sustituye a la antigua (`startActivityForResult` + `onActivityResult`), que funcionaba igual que los permisos: con un número de petición y un método compartido. La diapositiva del Paso 9 del Capítulo 5 todavía menciona `onActivityResult` por eso. Los permisos también se pueden pedir con un lanzador, que es la razón de que `onRequestPermissionsResult` salga tachado en Android Studio; el tutorial usa la forma clásica.

---

## El receptor de la búsqueda

`discoveryResult` es un **BroadcastReceiver**: un objeto que escucha avisos del sistema (*broadcasts*). Se registra una vez en `onCreate` con un `IntentFilter` de tres acciones, y desde entonces Android llama a su método `onReceive` cada vez que llega uno de esos avisos.

Una búsqueda produce siempre la misma secuencia: primero llega `ACTION_DISCOVERY_STARTED` (empieza la búsqueda), después un `ACTION_FOUND` por cada dispositivo encontrado y, al cabo de unos 12 segundos, `ACTION_DISCOVERY_FINISHED` (termina).

Como los tres llegan al mismo `onReceive`, lo primero que hace el método es mirar cuál ha llegado con `intent.getAction()`. Esto es necesario porque los avisos de empezar y terminar no traen ningún dispositivo: si se trataran como "dispositivo encontrado", se meterían valores `null` en la lista.

Cuando el aviso es `ACTION_FOUND`, se sacan del Intent el dispositivo, su nombre y su RSSI, y el dispositivo se añade a `deviceList` solo si no estaba ya, porque un mismo dispositivo puede aparecer varias veces. Cuando el aviso es `ACTION_DISCOVERY_FINISHED`, la lista ya está completa y, si no hay una conexión abierta, se llama a `mostrarListaDispositivos()` para que el usuario elija.

El **RSSI** es la intensidad de la señal, en dBm. Siempre es un número negativo, y cuanto más cerca de 0, más cerca está el dispositivo: alrededor de −40 dBm significa muy cerca, y alrededor de −90 dBm, lejos. Es útil en el laboratorio para distinguir el robot que tienes al lado de los de tus compañeros.

El receptor se escribe con `new BroadcastReceiver() { ... }` y no con una lambda (como los botones) porque `BroadcastReceiver` es una clase, y las lambdas solo sirven para interfaces de un único método, como `OnClickListener`.

---

## La conexión con el robot

### Sockets, UUID y flujos

Para hablar con el robot hace falta un **canal de comunicación** abierto entre el móvil y el módulo Bluetooth del robot. Ese canal es un **socket** (`BluetoothSocket`). Una vez abierto, el socket ofrece dos **flujos**: un `OutputStream` por el que se **envían** datos al robot y un `InputStream` por el que se **reciben** datos de él. La app guarda los tres como variables de la clase: `btSocket`, `outputStream` e `inputStream`.

Para crear el socket hay que indicar qué **tipo de servicio** se quiere usar en el otro dispositivo, y eso se hace con un **UUID**. Los módulos Bluetooth serie que usan los Arduino ofrecen el servicio **SPP** (*Serial Port Profile*, perfil de puerto serie), que emula un cable serie por Bluetooth. Su UUID es un valor estándar y siempre el mismo, y en el código está guardado en la constante `SPP_UUID`:

```java
private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
```

### Paso 5: `connect(device)`

El método `connect` recibe el dispositivo que el usuario ha elegido en la ventana. Lo primero que hace es **cancelar la búsqueda** si sigue en marcha: buscar ocupa la radio Bluetooth, y si no se para, la conexión es lenta o falla.

Después crea el socket con `device.createRfcommSocketToServiceRecord(SPP_UUID)` (RFCOMM es el protocolo que usa el SPP por debajo) y llama a `btSocket.connect()`. Si la conexión funciona, obtiene los dos flujos con `getInputStream()` y `getOutputStream()` y muestra "Conectado con..." en pantalla. Si falla (robot apagado, fuera de alcance o ya conectado a otro móvil), salta una excepción: el `catch` la registra en el Logcat como `ERROR: connect`, muestra "Error al conectar" y la app sigue funcionando.

`btSocket.connect()` **se queda esperando** hasta conectar o rendirse, lo que puede tardar uno o varios segundos. Siguiendo las diapositivas, la conexión se hace en el hilo principal (el que dibuja la pantalla y atiende los botones), así que **la pantalla se queda congelada** mientras se conecta. Si tardara más de 5 segundos, Android mostraría el aviso de "La aplicación no responde", con la opción de esperar.

### Paso 7: `disconnect()`

El botón DISCONNECT llama a `disconnect()`, que hace tres cosas. Primero **para el robot** enviándole `0`, para que no se quede moviéndose sin que nadie pueda pararlo. Después **cierra el socket**, lo que cierra también los dos flujos. Por último **deja las variables como al principio**: `btSocket`, `inputStream` y `outputStream` vuelven a `null`, y `enMovimiento` a `false`.

Ese último paso no es solo limpieza: el resto del código usa esas variables para saber si hay conexión. `enviar()` comprueba si `outputStream` es `null` para avisar de que no hay conexión, y el receptor comprueba `btSocket` antes de mostrar la ventana de dispositivos. Si no hay ninguna conexión abierta, `disconnect()` simplemente muestra "No hay ninguna conexión".

---

## Las órdenes al robot y la velocidad

### El protocolo del robot

El robot entiende órdenes muy sencillas: **un carácter seguido de un salto de línea** (`\n`), que le indica que la orden ha terminado. Las letras indican la **dirección** y los números, la **velocidad**:

| Orden | Significado | Botón / método |
| --- | --- | --- |
| `w` | Adelante | FORWARD · `forward()` |
| `s` | Atrás | BACKWARD · `backward()` |
| `a` | Girar a la izquierda | LEFT · `left()` |
| `d` | Girar a la derecha | RIGHT · `right()` |
| `q` | Moverse de lado a la izquierda, sin girar | ◄ SIDE · `sideLeft()` |
| `e` | Moverse de lado a la derecha, sin girar | SIDE ► · `sideRight()` |
| `0` | Velocidad 0: parado | STOP · `stop()` |
| `1`, `2`, `3` | Velocidad | Selector de velocidad |

Las letras siguen la distribución del teclado (`q w e` arriba, `a s d` abajo), como los controles de muchos videojuegos. Las diapositivas solo confirman los números `0` y `1`; que el robot acepte también `2` y `3` está pendiente de comprobar con su código (Capítulo 7).

### Paso 6: `enviar(orden)`

Todas las órdenes pasan por un único método, `enviar`, para no repetir el mismo código en cada botón. Recibe la orden (`"w"`, `"0"`...), le añade el `\n` y la escribe en el socket:

```java
byte[] bytes = (orden + "\n").getBytes();
outputStream.write(bytes);
outputStream.flush();
```

El socket transmite **bytes**, no texto, así que `getBytes()` convierte cada carácter en su código numérico (la `w`, por ejemplo, es el byte 119), que es lo que entiende el Arduino. `write` deja los bytes en el socket y `flush` obliga a enviarlos en ese mismo momento, sin esperar a acumular más datos; sin él, el robot podría reaccionar con retraso.

`enviar` **devuelve `true` o `false`** según si la orden se ha enviado bien. Si no hay conexión (`outputStream` es `null`), muestra "No conectado al robot" y devuelve `false`; si el envío falla (por ejemplo, porque se ha perdido la conexión), muestra "Error al enviar" y también devuelve `false`. Gracias a eso, los movimientos solo actualizan la pantalla cuando la orden ha llegado de verdad al robot.

### Cómo funciona la velocidad

El robot guarda la dirección y la velocidad por separado. Esto tiene una consecuencia importante: después de pulsar STOP, el robot se queda con **velocidad 0**, y si a continuación solo se le enviara una dirección, apuntaría hacia ella pero **no se movería**.

Por eso, cada botón de dirección no envía solo su letra, sino **la velocidad marcada en el selector seguida de la dirección**. Eso lo hace el método `mover`, que usan los seis movimientos:

```java
private void mover(String direccion, String descripcion) {
    String velocidad = getVelocidad();
    if (enviar(velocidad) && enviar(direccion)) {
        enMovimiento = true;
        ultimoMovimiento = descripcion;
        statusLabel.setText("Robot: " + descripcion + " (velocidad " + velocidad + ")");
    }
}
```

Por ejemplo, con la velocidad 2 marcada, pulsar FORWARD envía `2\n` y después `w\n`. El `&&` solo evalúa la segunda parte si la primera ha ido bien, así que si no hay conexión ni siquiera se intenta enviar la dirección. `getVelocidad()` averigua qué opción está marcada en el `RadioGroup` con `getCheckedRadioButtonId()`, que devuelve el ID del botón marcado, y lo traduce a `"1"`, `"2"` o `"3"`. STOP no usa `mover`: envía directamente `0`.

### Cambiar la velocidad con el robot en marcha

El selector tiene además su propio listener, `setOnCheckedChangeListener`, que Android ejecuta cada vez que cambia la opción marcada. Para decidir qué hacer, la app recuerda el estado del robot en dos variables: `enMovimiento`, que `mover` pone a `true` y `stop` y `disconnect` ponen a `false`, y `ultimoMovimiento`, que guarda hacia dónde se movía para el mensaje de pantalla.

Si el robot está en marcha, al cambiar la velocidad se le envía **al momento**. Si está parado, **no se envía nada**, porque enviar una velocidad a un robot parado lo pondría en movimiento; en ese caso, la velocidad elegida se aplicará al pulsar el siguiente botón de dirección. Así, el selector se usa de dos formas: los movimientos **leen** su valor cuando lo necesitan, y su listener **reacciona** cuando cambia.

---

## Ciclo de vida: `onCreate` y `onDestroy`

`onCreate` lo llama Android una vez, al abrir la pantalla, y en él se prepara todo, en este orden: se carga el diseño con `setContentView`, se enlazan los elementos con `findViewById`, se registra el receptor de la búsqueda, se lee el estado inicial del Bluetooth, se prepara el lanzador `enableBtLauncher` y se asignan las acciones de los botones y del selector. El orden importa: `findViewById` tiene que ir después de `setContentView`, porque antes la pantalla todavía no existe.

`onDestroy` lo llama Android cuando la pantalla se cierra definitivamente, ya sea al salir con el botón Atrás o al girar el móvil (Android la destruye y la vuelve a crear). Es la pareja de `onCreate`: **lo que se abre o se registra en `onCreate` o durante el uso de la app se cierra aquí**. Primero, si hay una conexión abierta, llama a `disconnect()`, que para el robot y cierra el socket; si no se hiciera, el módulo del robot podría quedarse ocupado y no dejar que nadie más se conectara. Después cancela la búsqueda si sigue en marcha, porque la hace el sistema y seguiría gastando batería. Por último da de baja el receptor con `unregisterReceiver`; si no se hiciera, Android lo limpiaría por su cuenta, pero dejaría un error de "fuga de memoria" en el Logcat.

---

## Cómo probarlo y leer el Logcat

La app escribe mensajes de seguimiento en el **Logcat** (pestaña inferior de Android Studio) con la etiqueta `Comprobar`. Para ver solo esos mensajes, se escribe `tag:Comprobar` en el filtro.

Sin el robot se puede comprobar casi todo: al pulsar CONNECT tienen que aparecer los avisos de permisos (si es la primera vez), la búsqueda y la ventana con los dispositivos cercanos. Los botones de movimiento, STOP y DISCONNECT deben mostrar "No conectado al robot" o "No hay ninguna conexión".

Con el robot, un uso completo produciría un Logcat parecido a este (con los permisos ya concedidos y el Bluetooth encendido):

```text
D  connectButton pulsado
D  Bluetooth encendido
D  bluetoothActive = true
D  Nombre del Bluetooth: OnePlus 7 Pro
D  Búsqueda iniciada: true
D  Búsqueda empezada
D  Encontrado: ROBOTIS_210_74 (B8:63:BC:00:B4:74)  RSSI -52 dBm
D  Encontrado: null (4C:3B:12:9A:07:E1)  RSSI -86 dBm
D  Búsqueda terminada: 2 dispositivos
D  Dispositivo elegido: ROBOTIS_210_74
D  Client connected
D  forButton pulsado
D  Enviado: 1
D  Enviado: w
D  Velocidad seleccionada: 2
D  Enviado: 2
D  stopButton pulsado
D  Enviado: 0
D  disconnectButton pulsado
D  Enviado: 0
D  Desconectado del robot
```

Los nombres, direcciones y valores de RSSI son de ejemplo. Si en lugar de `Client connected` aparece `ERROR: connect` con el mensaje `read failed, socket might closed or timeout`, el robot se ha encontrado pero no ha aceptado la conexión. Las causas más habituales son que otro móvil ya esté conectado a él, que no esté emparejado con el móvil (se puede emparejar desde *Ajustes > Bluetooth*; el PIN de estos módulos suele ser `0000` o `1234`) o que esté demasiado lejos.

Para repetir la prueba de permisos desde cero, se quitan en *Ajustes > Aplicaciones > My Application > Permisos > Dispositivos cercanos*, o se desinstala la app.

---

## Diferencias con las diapositivas del curso

El código sigue el tutorial, pero corrige o cambia varias cosas que en las diapositivas no funcionan tal cual, dan problemas o se han hecho de otra forma por indicación del profesor.

**Capítulo 5 (permisos y búsqueda):**

- **`BLUETOOTH_CONNECT` declarado en el manifest:** la diapositiva no lo declara, pero sí lo pide en el código, y un permiso no declarado se deniega sin mostrar el aviso.
- **El permiso se pide antes de lanzar `ACTION_REQUEST_ENABLE`:** en Android 12, lanzarlo sin `BLUETOOTH_CONNECT` cierra la app.
- **`isEnabled()` en lugar de `enabled()`:** el segundo no existe.
- **Métodos de permiso de búsqueda escritos a mano:** `hasDiscoveryPermission()` y `requestDiscoveryPermission()` se usan en las diapositivas, pero no aparecen en ninguna.
- **Registro del receptor en `onCreate`:** la diapositiva lo registra dentro de `startDiscovery()`, lo que lo volvería a registrar en cada búsqueda.
- **Baja del receptor en `onDestroy`:** la diapositiva nunca lo da de baja.
- **Comprobación de `getAction()` en el receptor:** la diapositiva no comprueba qué aviso ha llegado y metería `null` en la lista.
- **Nombre `statusLabel`** en lugar de `statusBar`, **`boolean`** en lugar de `Boolean` para `bluetoothActive` y **`Log.d`** en lugar de `Log.e` para los mensajes normales, porque no son errores.

**Capítulo 6 (conexión y envío):**

- **Elección del dispositivo por el usuario:** la diapositiva se conecta automáticamente al encontrar un robot con un nombre concreto escrito en el código. Por indicación del profesor, eso se ha sustituido por la ventana de elegir dispositivo, para no dejar ningún robot fijo en el código.
- **Variables y UUID declarados:** la diapositiva usa `btSocket`, `inputStream` y `outputStream` sin declararlos.
- **Búsqueda cancelada antes de conectar**, como recomienda la documentación de Android.
- **Un único método `enviar()`** en lugar de repetir el `try / catch` en cada movimiento, y que además devuelve si la orden se ha enviado bien.
- **Velocidad enviada antes de cada dirección**, para que el robot se mueva aunque antes se hubiera parado con STOP.
- **Selector de velocidad, movimientos laterales y botón DISCONNECT**, que no aparecen en las diapositivas.
- **Sin hilo secundario:** la conexión se hace en el hilo principal, como en las diapositivas, aunque eso congele la pantalla mientras se conecta.

---

## Pendiente y posibles mejoras

- **Comprobar las velocidades `2` y `3`** con el código del robot (Capítulo 7). Las diapositivas solo confirman `0` y `1`.
- **Elegir el dispositivo sin esperar a que termine la búsqueda** (pendiente de consultar con el profesor). Consistiría en abrir la ventana al empezar la búsqueda, ir añadiendo los dispositivos según aparecen y, al elegir uno, cancelar la búsqueda y conectarse directamente, sin esperar a los 12 segundos.
- **Conectar en un hilo secundario** para que la pantalla no se congele mientras se establece la conexión.
- **Recibir datos del robot** a través de `inputStream`, que ahora mismo se obtiene pero no se usa.
- **Detectar si se pierde la conexión** (por ejemplo, si el robot se apaga), para actualizar el estado en pantalla sin esperar a que falle un envío.
- **Guiar al usuario si deniega los permisos dos veces**, ya que entonces Android deja de mostrar el aviso y habría que indicarle que los active en *Ajustes*.
