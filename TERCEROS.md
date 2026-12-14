# Atribuciones y repositorios de referencia

El fork conserva la licencia [GPLv3 del proyecto](LICENSE). Parte de [yutils/Easycontrol](https://github.com/yutils/Easycontrol), que deriva de Easycontrol de saymzx. Se mantienen las atribuciones originales a [scrcpy](https://github.com/Genymobile/scrcpy), [dadb](https://github.com/mobile-dev-inc/dadb) y las bibliotecas ADB citadas en el código.

| Referencia revisada | Implementación | Licencia publicada |
| --- | --- | --- |
| [EasyControlNext, aeda990](https://github.com/shiyunjin/EasyControlNext/tree/aeda9901ebf53350491f5454a41269e791918662) | Integra una copia de LibADB y un adaptador de canal para aprovechar el cliente y la infraestructura de Easycontrol con depuración inalámbrica. | GPLv3 |
| [scrcpy-android, 96c040f](https://github.com/feggaa/scrcpy-android/tree/96c040fa6033b52e4050a18787969b94767b8001) | Su interfaz Kotlin llama una implementación nativa de SPAKE2 y TLS mediante JNI y entrega al código nativo una clave RSA codificada. | MIT para el proyecto |
| [scrcpy-client-for-android, caa279a](https://github.com/dhun2666/scrcpy-client-for-android/tree/caa279a5bda17aa14bcaac76feb9ee7951d9a8f4) | Mantiene una variante de LibADB, descubre puertos de conexión y vinculación por NSD y documenta sus cambios y dependencias criptográficas. | Apache-2.0 para el código propio y avisos independientes para terceros |
| [libadb-android, e07f748](https://github.com/MuntashirAkon/libadb-android/tree/e07f748785698132bbbeea9593adc64f2c1e7438) | Implementa el protocolo de vinculación SPAKE2 sobre TLS, el intercambio de información del par y el cambio de transporte con STLS. Es la fuente de las clases de vinculación que usa este fork. | Apache-2.0 o GPL-3.0-or-later, con avisos de terceros |
| [PadKite, f02f290](https://github.com/bonorca/PadKite/tree/f02f290e114b96823f01c933b832310087addd97) | Prioriza ventana flotante y restauración de pantalla. Su guía delega el emparejamiento en el ejecutable ADB desde Termux o una computadora. | GPLv3 |

## Bibliotecas incluidas

- **LibADB Android** de Muntashir Al-Islam. Se incorporaron sus clases de emparejamiento desde el commit de la tabla bajo Apache-2.0. Los cambios locales extraen el GUID recibido, limitan la espera de socket, limpian el código y las claves efímeras, cierran recursos en caso de fallo y llaman directamente al exportador TLS de Conscrypt. Se conservan los encabezados originales y los [textos de licencia](licenses/).
- **Conscrypt Android 2.5.3** de Google. Se usa para TLS 1.3 y para el exportador TLS del protocolo de emparejamiento. Incluye avisos de BoringSSL y Chromium. [Código fuente](https://github.com/google/conscrypt/tree/2.5.3).
- **Spake2-Java 3.0.0** de Muntashir Al-Islam. Implementación LGPLv3 de SPAKE2 con componentes EdDSA de dominio público. [Código fuente correspondiente](https://github.com/MuntashirAkon/spake2-java/tree/39dc3b803874bebbaf0237bc9d6bba2ea0b3f31b).
- **Bouncy Castle 1.87**. Primitivas de intercambio y creación de certificados X.509. [Licencia y código fuente](https://github.com/bcgit/bc-java/tree/r1rv87).
- **AndroidX AppCompat**. [Código y licencia Apache-2.0](https://android.googlesource.com/platform/frameworks/support/).

Para ejercer las opciones de modificación de LGPLv3 podés compilar este repositorio con una versión modificada de Spake2-Java. Cambiá la declaración de esa dependencia en `easycontrol/app/build.gradle` por `implementation files('/ruta/al/spake2-java-modificado.jar')` y reconstruí e instalá siguiendo la [guía](INSTALACION.md). Una instalación firmada con otra clave requiere retirar la instalación anterior del mismo identificador o elegir un identificador distinto para tu compilación.

La captura en Android moderno usa el mecanismo de pantalla virtual de [scrcpy](https://github.com/Genymobile/scrcpy/blob/master/server/src/main/java/com/genymobile/scrcpy/video/ScreenCapture.java), proyecto bajo Apache-2.0.

Documentación de protocolo usada para la auditoría: [mDNS de ADB](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/adb_mdns.cpp), [cliente de vinculación AOSP](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/client/adb_wifi.cpp), [autenticación del daemon](https://android.googlesource.com/platform/packages/modules/adb/+/refs/heads/main/daemon/auth.cpp) y [Android NsdManager](https://developer.android.com/reference/android/net/nsd/NsdManager).
