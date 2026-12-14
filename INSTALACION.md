# Easycontrol local

El fork se instala como **Easycontrol** con el identificador `io.github.djpallax.easycontrol`. Puede convivir con la aplicación original. La variante de desarrollo agrega el sufijo `.debug`.

## Compilar en Arch Linux

Se usaron OpenJDK 25, Android SDK Platform 35, Build-Tools 37.0.0 y ADB. El proyecto compila el código Java para Java 17. El wrapper descarga Gradle 9.9.1 durante la primera compilación. Para verificar el espacio y usar herramientas ya instaladas:

```sh
df -h .
java -version
adb version
```

Descargá [SDK Platform 35](https://dl.google.com/android/repository/platform-35_r02.zip) y [Build-Tools 37](https://dl.google.com/android/repository/build-tools_r37_linux.zip) después de leer las [condiciones del SDK](https://developer.android.com/studio/terms). Podés usar el paquete `android-tools` de Arch para ADB. La compilación no utiliza Android Studio, un emulador ni el NDK.

```sh
sdk="$HOME/Android/Sdk"
mkdir -p "$sdk/platforms" "$sdk/build-tools"
unzip platform-35_r02.zip -d "$sdk/platforms"
unzip build-tools_r37_linux.zip -d "$sdk/build-tools"
mv "$sdk/build-tools/android-37.0" "$sdk/build-tools/37.0.0"
printf 'sdk.dir=%s\n' "$sdk" > easycontrol/local.properties
```

### Firmar e instalar

Usá siempre la misma clave para actualizar esta instalación. La compilación busca el archivo `easycontrol.p12` y un `signing.properties` con una propiedad `storePassword` en `~/.config/easycontrol`. La variable `EASYCONTROL_SIGNING_DIR` permite elegir otra ubicación. Creá el directorio y los archivos fuera del repositorio con permisos privados.

```sh
umask 077
mkdir -p "$HOME/.config/easycontrol"
keytool -genkeypair -storetype PKCS12 \
  -keystore "$HOME/.config/easycontrol/easycontrol.p12" \
  -alias easycontrol -keyalg RSA -keysize 3072 -validity 10000
```

Escribí en `signing.properties` la propiedad `storePassword` con la contraseña definida al crear el almacén. Luego ejecutá:

```sh
cd easycontrol
./gradlew :app:assembleRelease
adb devices -l
adb install -r app/build/outputs/apk/release/Easycontrol_v1.6.2_release.apk
```

Para desarrollo también podés ejecutar `./gradlew :app:assembleDebug` e instalar el APK de `app/build/outputs/apk/debug/`. Gradle firma esa variante con la clave de depuración local.

## Conectar dos Android

1. Conectá ambos dispositivos a la misma red Wi-Fi. Abrí Easycontrol y concedé el permiso para mostrar ventanas flotantes en el dispositivo que va a controlar.
2. En el equipo que querés controlar, abrí **Opciones de desarrollador → Depuración inalámbrica → Vincular dispositivo con un código de vinculación**. Android 11 o posterior ofrece este flujo.
3. En **Dispositivos cercanos**, tocá **Vincular dispositivo** e ingresá los seis dígitos. Tocá el dispositivo vinculado cuando aparezca disponible. Android anuncia puertos independientes para vincular y para conectar.
4. Al volver a abrir Easycontrol, tocá la entrada guardada. La app busca el GUID de ADB anunciado y resuelve el endpoint actual. Si Android regenera la clave TLS de `adbd`, repetí el emparejamiento. Una pulsación larga permite quitar la entrada local. Para revocar el acceso en Android, quitá Easycontrol desde los dispositivos vinculados de **Depuración inalámbrica**.

Easycontrol anuncia su presencia mientras la pantalla principal está visible. La presencia indica que la app está abierta. Android publica los servicios de depuración de forma independiente y conserva la autorización del usuario. Si la red aísla sus clientes o bloquea multicast, la lista puede quedar vacía. Las conexiones manuales del fork siguen disponibles desde **+**, y USB conserva su flujo de autorización.

### Depuración inalámbrica en la pantalla principal

En Android 11 o posterior, el interruptor refleja la configuración **de este equipo**. Para controlar el Samsung desde la Lenovo, activalo en el Samsung. La tablet puede controlar sin activar su propia depuración. Android puede pedir autorización para la red o desactivar la función al cambiar de Wi-Fi. Una autorización previa del dispositivo sigue siendo necesaria.

En una instalación común el botón abre Opciones de desarrollador. Para cambiar el ajuste directamente, el propietario puede conceder por USB un permiso amplio que también permite modificar otros ajustes protegidos. Concedelo solo a un APK de confianza. Reemplazá SERIAL por el identificador obtenido con `adb devices`. La segunda orden revoca el permiso.

```sh
adb -s SERIAL shell pm grant io.github.djpallax.easycontrol android.permission.WRITE_SECURE_SETTINGS
adb -s SERIAL shell pm revoke io.github.djpallax.easycontrol android.permission.WRITE_SECURE_SETTINGS
```

Con la app visible, la presencia local anuncia el modelo y, si Android lo permite, el estado de depuración. La indicación **Depuración apagada** evita intentar puertos antiguos. El estado anunciado solo informa a la interfaz. La identidad se comprueba por TLS. Si el equipo figura encendido pero no responde, revisá el enlace Wi-Fi. En las pruebas, volver a conectar la Lenovo a la red recuperó temporalmente el tráfico entre los equipos.

### Controlar el S23 desde la Lenovo sin router

1. Completá primero la vinculación y una conexión TLS en una red compartida. Así la Lenovo conserva la huella del S23. En el punto de acceso de esta tablet, Android no entregó los anuncios mDNS necesarios para vincular desde cero.
2. En la Lenovo, apagá el Wi-Fi si querés desconectarla del router. En Easycontrol tocá **Crear red local sin Internet** y permití el acceso a dispositivos cercanos. Esta función usa el punto de acceso local de Android 13 o posterior. Mantené abierta la actividad principal. Al destruirse, libera la red.
3. Tocá **Red local activa** para consultar el nombre y la contraseña temporales. En el S23, conectate a esa red y aceptá mantener la conexión sin Internet. Activá **Depuración inalámbrica** para esa red.
4. Si el equipo aparece disponible, tocá **Conectar**. Si figura sin conexión, tocá **Ingresar IP** en la entrada guardada. Escribí la IPv4 privada indicada por los detalles de **Wi-Fi** del S23 seguida de dos puntos y del puerto de **Depuración inalámbrica**, por ejemplo `10.0.0.12:34567`. Samsung puede mostrar la IP de datos móviles en la pantalla de depuración. El puerto del diálogo de seis dígitos solo sirve para vincular. La conexión manual comprueba la misma huella TLS.
5. Para escuchar el audio, activá el volumen multimedia en la Lenovo. Para terminar, cerrá la ventana, desactivá la depuración inalámbrica si ya no la usás y tocá **Red local activa → Apagar red** en la Lenovo.

## Seguridad del transporte

- `_adb-tls-pairing._tcp` se usa para el intercambio TLS y SPAKE2. El código no va a preferencias ni a registros. La clave RSA del cliente se cifra con AES-GCM mediante una clave guardada en Android Keystore y se mantiene en el directorio privado excluido de copias de seguridad. La clave se descifra en memoria para realizar la autenticación TLS.
- `_adb-tls-connect._tcp` se usa para sesiones de depuración inalámbrica. Easycontrol exige la transición ADB a TLS 1.3 antes de abrir servicios. El servidor abre un socket Unix con un nombre aleatorio y comprueba las credenciales de los procesos que se conectan. Video, audio, portapapeles, archivos y control de una sesión segura pasan por ADB cifrado.
- El emparejamiento aporta un GUID autenticado por el intercambio con código. AOSP usa claves distintas para el servidor de emparejamiento y para `adbd`. Easycontrol fija la huella de la clave pública de `adbd` al establecer la primera sesión en la dirección usada para vincular. El anuncio mDNS por sí solo puede ser falsificado y la primera fijación confía en la red y en ese endpoint. Las conexiones posteriores comprueban la huella antes de abrir el servidor de control.
- `_adb._tcp` identifica ADB tradicional. Sus conexiones y el streaming directo heredado pueden usar texto claro. La lista de cercanos solicita confirmación antes de iniciarlas.
- El receptor USB del sistema escucha acciones protegidas. La respuesta al permiso USB se recibe de forma privada. El broadcast de control remoto se eliminó. La actividad pública para adjuntos USB verifica que el dispositivo esté conectado y autorizado.
- Se retiraron el actualizador HTTP, los enlaces externos de ajustes y la comprobación de activación de la actividad USB. La app conserva acceso a la red para ADB, descubrimiento local y las direcciones que el usuario introduce manualmente.

Consultá las [atribuciones y fuentes](TERCEROS.md).

## Verificación en dispositivos físicos

- Se compiló y firmó el APK de lanzamiento en Arch y se instaló por ADB/USB junto al paquete original. La pantalla principal abrió en español.
- El teléfono resolvió cuatro anuncios DNS-SD de prueba publicados desde Arch. Mostró la presencia de Easycontrol, ADB tradicional y dos puertos diferentes para conexión TLS y emparejamiento.
- Una prueba de instrumentación ejecutó el cliente Android contra el `adbd` inalámbrico del mismo S23. Aceptó el código de seis dígitos de Android, abrió una shell sobre TLS, reconectó con la huella fijada, subió y ejecutó el servidor original adaptado y leyó las cabeceras de audio y video desde el socket Unix. La sesión anunció audio activo y video de 288 × 640.
- Cada equipo mostró al otro en la lista de presencia cuando la pantalla principal de Easycontrol estaba abierta en ambos.
- Con un Galaxy S23 (Android 16) como controlador y una Lenovo TB375FC (Android 17) como receptor, el APK de lanzamiento vinculó ambos mediante código y mostró el video H.265 de la tablet en la ventana flotante. Se comprobó el botón Inicio y se abrió el ajuste de Pantalla de la Lenovo tocando dentro de la imagen remota. El S23 inicializó el decodificador Opus.
- La tablet cambió el puerto de depuración de 40657 a 33747. El mismo dispositivo guardado reconectó con un toque, conservó la huella TLS y abrió la ventana por el puerto nuevo.
- En sentido inverso, la Lenovo controló el Galaxy S23+ con video H.265 en una ventana flotante. También funcionó con los dos equipos fuera de la red doméstica. La tablet creó la red local desde Easycontrol y se verificó el socket entre las dos IP de esa red, con nueva IP y puerto del teléfono. El botón Inicio de la ventana cambió la actividad del S23 al lanzador.
- En ambas redes se reprodujeron 733 Hz, silencio y 1187 Hz en el S23. Un medidor de la mezcla digital de salida de Android en la Lenovo detectó los tonos en orden y el intervalo de silencio. La medición no incluye el altavoz físico ni contenidos protegidos.
- Una instalación de desarrollo separada en la Lenovo, sin preferencias ni vinculaciones previas, mostró el modelo del S23 mediante el anuncio de Easycontrol en la red compartida. Se conservó el historial de la versión de lanzamiento.
- El USB se usó para instalar, dirigir las pruebas y medir resultados desde Arch. Quedan por verificar un enlace USB directo entre los dos Android y una sesión completa con ADB tradicional.
- Con el permiso opcional concedido en ambos dispositivos, se verificó la transición encendida → apagada → encendida en cada equipo y el estado remoto en la lista. Se inició una sesión desde la fila del modelo Samsung después del cambio de puerto.
- El control flotante convivió con ventanas nativas de tamaño libre en One UI y LineageOS 24. Un toque en la imagen de la Lenovo cambió el color de una vista de prueba del Samsung y la tablet mostró el cambio. No se verificaron todas las configuraciones de pantalla dividida ni DeX.
- Se midió el tiempo desde el evento táctil de la Lenovo hasta la actualización de su textura con el cambio de color remoto. La mediana inicial fue 108 ms (15 muestras) y con los ajustes de transporte y decodificación fue 99,5 ms (14 cambios detectados en 15 toques). Son tandas cortas sobre una red variable. La medición excluye el tiempo físico del panel y hubo pérdidas de conectividad en otras tandas.
