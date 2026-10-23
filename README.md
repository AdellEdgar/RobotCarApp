# My Application · Control de un robot Arduino por Bluetooth

App Android escrita en Java para la asignatura de **Redes y Móviles**. Su objetivo final es controlar un robot Arduino por Bluetooth. En su estado actual (Capítulo 5 del tutorial), la app tiene la interfaz de control completa y, al pulsar **CONNECT**, comprueba que el Bluetooth del móvil está disponible, pide los permisos necesarios, pide al usuario que lo encienda si está apagado y busca los dispositivos Bluetooth cercanos.

Todavía **no se conecta al robot ni le envía órdenes**: eso llegará en los siguientes capítulos.

---

## Índice

1. [Requisitos](#requisitos)
2. [Estructura del proyecto](#estructura-del-proyecto)
3. [La interfaz](#la-interfaz)
4. [Permisos](#permisos)
5. [El recorrido completo al pulsar CONNECT](#el-recorrido-completo-al-pulsar-connect)
6. [Los Intents, explicados a fondo](#los-intents-explicados-a-fondo)
7. [El lanzador `enableBtLauncher`, explicado a fondo](#el-lanzador-enablebtlauncher-explicado-a-fondo)
8. [El receptor de la búsqueda](#el-receptor-de-la-búsqueda)
9. [Ciclo de vida: `onCreate` y `onDestroy`](#ciclo-de-vida-oncreate-y-ondestroy)
10. [Cómo probarlo y leer el Logcat](#cómo-probarlo-y-leer-el-logcat)
11. [Diferencias con las diapositivas del curso](#diferencias-con-las-diapositivas-del-curso)
12. [Pendiente](#pendiente)

---

## Requisitos

La app está pensada para móviles con **Android 12 (API 31) o superior**, porque usa los permisos de Bluetooth que aparecieron en esa versión. Se ha probado en un **OnePlus 7 Pro con Android 12**. Tiene que probarse en un móvil real: el emulador de Android Studio no tiene Bluetooth de verdad.

Para que la búsqueda encuentre algo, hace falta tener cerca **otro dispositivo Bluetooth visible**, por ejemplo otro móvil con la pantalla de ajustes de Bluetooth abierta, unos auriculares en modo emparejamiento o, más adelante, el módulo Bluetooth del robot.

---

## Estructura del proyecto

Los archivos que importan son tres. **`activity_main.xml`** (en `app/res/layout`) describe cómo se ve la pantalla: qué botones hay y dónde están colocados. **`MainActivity.java`** (en `app/java/com.example.myapplication`) contiene toda la lógica: qué pasa al pulsar cada botón y cómo se maneja el Bluetooth. Y **`AndroidManifest.xml`** (en `app/manifests`) es la "ficha" de la app para el sistema: qué pantallas tiene y qué permisos necesita.

La idea de fondo es que **el XML dice cómo se ve la pantalla y el Java dice qué hace**. Los dos se conectan a través de los IDs: cada botón del XML tiene un `android:id`, y desde Java se localiza con `findViewById(R.id.nombreDelId)`.

---

## La interfaz

La pantalla tiene una **cruceta de control** (FORWARD, LEFT, STOP, RIGHT y BACKWARD), dos botones de conexión (**CONNECT** y **DISCONNECT**) y un texto de estado abajo (`statusLabel`), donde la app va mostrando mensajes al usuario.

Todo está colocado con un `ConstraintLayout`. El botón **STOP** es el único anclado directamente a la pantalla: está centrado en horizontal y situado arriba con un *bias* vertical y un margen superior. Todos los demás cuelgan de él: LEFT y RIGHT a sus lados, FORWARD encima, BACKWARD debajo, CONNECT y DISCONNECT debajo de BACKWARD (alineados con LEFT y RIGHT) y, por último, el texto de estado. Así, si se mueve STOP, se mueve todo el bloque, y la cruceta mantiene su forma en cualquier tamaño de pantalla.

En el XML ningún botón tiene información sobre su acción. Las acciones se asignan desde Java con `setOnClickListener`, dentro de `onCreate`.

---

## Permisos

### En el manifest

```xml
<uses-permission android:name="android.permission.BLUETOOTH_CONNECT"/>
<uses-permission android:name="android.permission.BLUETOOTH_SCAN"
    android:usesPermissionFlags="neverForLocation" />
<uses-permission android:name="android.permission.BLUETOOTH_ADVERTISE"/>
```

Desde Android 12, el Bluetooth usa tres permisos propios. `BLUETOOTH_CONNECT` permite conectarse a dispositivos, ver los ya emparejados, leer el nombre del Bluetooth del móvil y pedir que se encienda. `BLUETOOTH_SCAN` permite buscar dispositivos cercanos. `BLUETOOTH_ADVERTISE` permite que el propio móvil sea visible para otros; esta app no lo necesita, pero no hace daño tenerlo.

El atributo `neverForLocation` es una promesa a Android de que la app no usa la búsqueda para averiguar dónde está el usuario. Gracias a él, en Android 12 no hace falta pedir permiso de ubicación ni tener la ubicación activada para buscar dispositivos.

Los permisos antiguos (`BLUETOOTH`, `BLUETOOTH_ADMIN` y los de ubicación) no aparecen porque Android 12 ya no los usa: fueron sustituidos por los tres anteriores.

### En tiempo de ejecución

`BLUETOOTH_CONNECT` y `BLUETOOTH_SCAN` son permisos "peligrosos". Esto significa que **declararlos en el manifest no basta**: además, el usuario tiene que aceptarlos en un aviso mientras usa la app. En el código, esto se hace en dos pasos:

- **Comprobar** si ya está concedido, con `ActivityCompat.checkSelfPermission(...)`.
- **Pedirlo** si no lo está, con `ActivityCompat.requestPermissions(...)`.

Lo más importante de entender es que **pedir un permiso no espera a la respuesta**. `requestPermissions` muestra el aviso y el código sigue ejecutándose. La respuesta llega más tarde, cuando el usuario pulsa Permitir o No permitir, y Android la entrega a un método distinto: `onRequestPermissionsResult`. Por eso, después de pedir un permiso, el código hace `return` y "se queda esperando"; el recorrido continúa desde `onRequestPermissionsResult`.

Como ese método recibe las respuestas de **todos** los permisos que se pidan, cada petición lleva un número que la identifica: `REQUEST_BLUETOOTH_CONNECT = 777` y `REQUEST_BLUETOOTH_SCAN = 778`. Android devuelve ese número junto con la respuesta, y así sabemos a qué permiso corresponde. Es como el número de ticket de la charcutería.

El aviso que ve el usuario dice algo como *"¿Permitir que My Application busque, se conecte y determine la posición relativa de dispositivos cercanos?"*. Ese texto lo escribe Android, no la app, y describe el **grupo** "Dispositivos cercanos" completo. Por eso habla de buscar aunque en ese momento solo se esté pidiendo `BLUETOOTH_CONNECT`. Cuando después se pide `BLUETOOTH_SCAN`, normalmente ya no aparece ningún aviso: como el usuario aceptó el grupo, Android lo concede directamente. Aun así, hay que pedirlo en el código.

---

## El recorrido completo al pulsar CONNECT

Este es el esquema general. Debajo se explica cada paso en detalle.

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
```

Conviene distinguir dos tipos de métodos. Unos los **llama Android** cuando ocurre algo, y nunca se llaman a mano: `onCreate`, `onDestroy`, `onRequestPermissionsResult`, `onReceive`, el código de cada botón y el del lanzador `enableBtLauncher`. Los otros los **llamamos nosotros** desde nuestro propio código: `comprobarBluetooth`, `mostrarNombreBluetooth`, `startDiscovery`, `hasDiscoveryPermission`, `requestDiscoveryPermission` y `setBluetoothActive`.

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

### Paso 4: el receptor `discoveryResult`

Mientras el sistema busca, va lanzando avisos, y el receptor `discoveryResult` los escucha. Android llama a su método `onReceive` cada vez que llega uno. Se explica en detalle en [El receptor de la búsqueda](#el-receptor-de-la-búsqueda).

---

## Los Intents, explicados a fondo

### Qué es un Intent

Un **Intent** es un **mensaje** que se usa en Android para pedir que ocurra algo. Se puede imaginar como un sobre: por fuera lleva escrita una **acción** ("encender el Bluetooth", "abrir una pantalla", "se ha encontrado un dispositivo"...) y, opcionalmente, dentro lleva **datos adicionales**, que se llaman *extras*.

Los Intents son la forma en que se comunican entre sí las distintas partes de Android: tu app con el sistema, el sistema con tu app y unas apps con otras. Una app no puede, por ejemplo, abrir directamente la pantalla de ajustes del Bluetooth ni encenderlo por su cuenta, pero sí puede **enviar un Intent pidiéndoselo al sistema**.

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

El lanzador es la forma moderna, y sustituye a la antigua (`startActivityForResult` + `onActivityResult`), que funcionaba igual que los permisos: con un número de petición y un método compartido. La diapositiva del Paso 9 todavía menciona `onActivityResult` por eso. Los permisos también se pueden pedir con un lanzador, que es la razón de que `onRequestPermissionsResult` salga tachado en Android Studio; el tutorial usa la forma clásica.

---

## El receptor de la búsqueda

`discoveryResult` es un **BroadcastReceiver**: un objeto que escucha avisos del sistema (*broadcasts*). Se registra una vez en `onCreate` con un `IntentFilter` de tres acciones, y desde entonces Android llama a su método `onReceive` cada vez que llega uno de esos avisos.

Una búsqueda produce siempre la misma secuencia: primero llega `ACTION_DISCOVERY_STARTED` (empieza la búsqueda), después un `ACTION_FOUND` por cada dispositivo encontrado y, al cabo de unos 12 segundos, `ACTION_DISCOVERY_FINISHED` (termina).

Como los tres llegan al mismo `onReceive`, lo primero que hace el método es mirar cuál ha llegado con `intent.getAction()`. Esto es necesario porque los avisos de empezar y terminar no traen ningún dispositivo: si se trataran como "dispositivo encontrado", se meterían valores `null` en la lista. Cuando el aviso es `ACTION_FOUND`, se sacan del Intent el dispositivo, su nombre y su RSSI, y el dispositivo se añade a `deviceList` solo si no estaba ya, porque un mismo dispositivo puede aparecer varias veces. Cuando el aviso es `ACTION_DISCOVERY_FINISHED`, la lista ya está completa y se muestra cuántos dispositivos se han encontrado.

El **RSSI** es la intensidad de la señal, en dBm. Siempre es un número negativo, y cuanto más cerca de 0, más cerca está el dispositivo: alrededor de −40 dBm significa muy cerca, y alrededor de −90 dBm, lejos. El nombre puede llegar como `null`, porque muchos dispositivos no lo comparten.

El receptor se escribe con `new BroadcastReceiver() { ... }` y no con una lambda (como los botones) porque `BroadcastReceiver` es una clase, y las lambdas solo sirven para interfaces de un único método, como `OnClickListener`.

---

## Ciclo de vida: `onCreate` y `onDestroy`

`onCreate` lo llama Android una vez, al abrir la pantalla, y en él se prepara todo, en este orden: se carga el diseño con `setContentView`, se enlazan los botones con `findViewById`, se registra el receptor de la búsqueda, se lee el estado inicial del Bluetooth, se prepara el lanzador `enableBtLauncher` y se asignan las acciones de los botones. El orden importa: `findViewById` tiene que ir después de `setContentView`, porque antes la pantalla todavía no existe.

`onDestroy` lo llama Android cuando la pantalla se cierra definitivamente, ya sea al salir con el botón Atrás o al girar el móvil (Android la destruye y la vuelve a crear). Es la pareja de `onCreate`: **lo que se registra en `onCreate` se da de baja en `onDestroy`**. Aquí se cancela la búsqueda si sigue en marcha, porque la hace el sistema y seguiría gastando batería, y se da de baja el receptor con `unregisterReceiver`. Si no se hiciera, Android lo limpiaría por su cuenta, pero dejaría un error de "fuga de memoria" en el Logcat.

---

## Cómo probarlo y leer el Logcat

La app escribe mensajes de seguimiento en el **Logcat** (pestaña inferior de Android Studio) con la etiqueta `Comprobar`. Para ver solo esos mensajes, se escribe `tag:Comprobar` en el filtro.

Para probar el recorrido completo desde cero, conviene quitar el permiso en *Ajustes > Aplicaciones > My Application > Permisos > Dispositivos cercanos* (o desinstalar la app), apagar el Bluetooth y tener otro dispositivo Bluetooth visible cerca. Al pulsar CONNECT deberían aparecer el aviso de "Dispositivos cercanos", luego el de activar el Bluetooth, y después la búsqueda. Un Logcat típico de esa prueba sería:

```text
D  bluetoothActive = false
D  connectButton pulsado
D  Sin permiso BLUETOOTH_CONNECT, lo pido
D  Permiso BLUETOOTH_CONNECT concedido
D  Bluetooth apagado, pido encenderlo
D  bluetoothActive = false
D  El usuario ha encendido el Bluetooth
D  bluetoothActive = true
D  Nombre del Bluetooth: OnePlus 7 Pro
D  Sin permiso BLUETOOTH_SCAN, lo pido
D  Permiso BLUETOOTH_SCAN concedido
D  Búsqueda iniciada: true
D  Búsqueda empezada
D  Encontrado: Galaxy A52 (XX:XX:XX:XX:XX:XX)  RSSI -58 dBm
D  Encontrado: null (XX:XX:XX:XX:XX:XX)  RSSI -84 dBm
D  Búsqueda terminada: 2 dispositivos
```

Los dispositivos y los valores de RSSI son de ejemplo. Una vez concedidos los permisos, Android los recuerda, y en las siguientes pulsaciones ya no aparecen las líneas de "lo pido".

---

## Diferencias con las diapositivas del curso

El código sigue el tutorial, pero corrige varias cosas que en las diapositivas no funcionan tal cual o dan problemas:

- **`BLUETOOTH_CONNECT` declarado en el manifest:** la diapositiva no lo declara, pero sí lo pide en el código, y un permiso no declarado se deniega sin mostrar el aviso.
- **El permiso se pide antes de lanzar `ACTION_REQUEST_ENABLE`:** en Android 12, lanzarlo sin `BLUETOOTH_CONNECT` cierra la app.
- **`isEnabled()` en lugar de `enabled()`:** el segundo no existe.
- **Métodos de permiso de búsqueda escritos a mano:** los métodos `hasDiscoveryPermission()` y `requestDiscoveryPermission()` se usan en las diapositivas, pero no aparecen en ninguna.
- **Registro del receptor en `onCreate`:** la diapositiva lo registra dentro de `startDiscovery()`, lo que lo volvería a registrar en cada búsqueda.
- **Baja del receptor en `onDestroy`:** la diapositiva nunca lo da de baja.
- **Comprobación de `getAction()` en el receptor:** la diapositiva no comprueba qué aviso ha llegado y metería `null` en la lista.
- **Nombre `statusLabel`** en lugar de `statusBar`.
- **`boolean`** en lugar de `Boolean` para `bluetoothActive`.
- **`Log.d`** en lugar de `Log.e` para los mensajes normales, porque no son errores.

---

## Pendiente

- Mostrar en pantalla la lista de dispositivos encontrados para que el usuario elija uno.
- Conectarse al módulo Bluetooth del robot. Antes de conectar, siempre hay que cancelar la búsqueda, o la conexión será lenta o fallará.
- Hacer que los botones de la cruceta envíen órdenes al robot.
- Cerrar la conexión en `onDestroy` y con el botón DISCONNECT.
