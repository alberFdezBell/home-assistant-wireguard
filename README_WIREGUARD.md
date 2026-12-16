# Home Assistant Android — Edición WireGuard

Esta es una edición personalizada de la aplicación oficial de Home Assistant para Android (variante `minimal`, sin dependencias de Google Play Services) que incluye un **cliente WireGuard embebido** configurable por servidor, conmutación automática inteligente entre tu red local y datos móviles, y almacenamiento cifrado en el dispositivo.

---

## 1. Cómo instalar y actualizar la app

### Si ya tienes instalada la app oficial de Home Assistant
- **No podrás instalar esta app encima de la oficial** porque ambas comparten el mismo identificador de paquete (`io.homeassistant.companion.android`), pero están firmadas con **claves criptográficas distintas** (la clave oficial de Google Play frente a la firma propia de este repositorio).
- Android bloqueará la actualización directa con un error de conflicto de paquete o *"La aplicación no se ha instalado"*.
- **Qué debes hacer la primera vez:**
  1. **Desinstala** la aplicación oficial de Home Assistant de tu teléfono. *(Tu servidor Home Assistant, dashboards, usuarios y automatizaciones no se pierden; solo tendrás que volver a iniciar sesión en la app).*
  2. **Instala** el `.apk` descargado desde la última **Release** de este repositorio.
  3. Si aparece el aviso de **Google Play Protect** (*"Aplicación bloqueada para proteger tu dispositivo"*), es normal la primera vez por tratarse de una firma nueva: pulsa **Más detalles → Instalar de todos modos**.

### Actualizaciones futuras (sin perder datos)
- Una vez instalada esta edición WireGuard, **todas las versiones futuras** publicadas en las Releases de este repositorio están firmadas con **exactamente la misma clave**.
- Para actualizar, simplemente descarga el nuevo `.apk` e **instálalo encima** del anterior: Android conservará tu sesión, tus servidores, tus preferencias y tus configuraciones de WireGuard sin necesidad de desinstalar ni reconfigurar nada.

---

## 2. Cómo configurar un servidor y escanear el QR de WireGuard

1. Abre la app e inicia sesión en tu servidor Home Assistant como de costumbre.
2. Ve a **Ajustes → Aplicación complementaria → [Tu servidor]**.
3. Pulsa en **VPN Connection (WireGuard)**.
4. Pulsa **Scan WireGuard QR** y apunta la cámara al código QR de tu peer WireGuard (o pulsa **Paste .conf text** para pegar el texto `.conf` manualmente).
   - La app valida la sintaxis del `.conf` y guarda la configuración cifrada en el dispositivo mediante **Android Keystore (`AES256_GCM`)**.
   - Por seguridad, esta pantalla bloquea capturas de pantalla (`FLAG_SECURE`) y oculta tu `PrivateKey`.
5. Revisa las dos URLs de conexión:
   - **URL to open over VPN:** Dirección de tu Home Assistant accesible a través del túnel WireGuard (ej. `http://192.168.10.93` o `http://192.168.1.50:8123`).
   - **Local home network URL:** Dirección directa cuando estás en la Wi-Fi de tu casa (ej. `http://192.168.0.93` o `http://192.168.1.50:8123`).
6. Activa el interruptor **Automatic WireGuard VPN**. La primera vez Android te pedirá permiso para crear conexiones VPN (`VpnService`); acéptalo una sola vez.

---

## 3. Cómo funciona la conmutación automática

- **En la Wi-Fi de tu casa:** Al detectar Wi-Fi, la app realiza un sondeo rápido (≤ 350 ms) a tu *Local home network URL* (sin necesitar permisos de ubicación ni leer el nombre del Wi-Fi). Si responde, mantiene WireGuard apagado y entra por conexión directa.
- **En datos móviles o en una Wi-Fi ajena:** Si no estás en tu red local, levanta automáticamente el túnel WireGuard, muestra un aviso sutil en la parte superior mientras conecta y carga tu servidor usando la *URL to open over VPN*.
- **Ahorro de batería:** Cuando pasas la app a segundo plano, tras un margen de cortesía de **30 segundos**, el túnel WireGuard se desconecta automáticamente para no consumir batería.

---

## 4. Seguridad y privacidad

- Todas las configuraciones WireGuard (incluida la `PrivateKey`) se almacenan cifradas en reposo en tu teléfono con **Android Keystore**.
- No se registran claves privadas, archivos `.conf` ni endpoints en los logs del sistema.
- Esta variante (`minimal`) no incluye librerías de seguimiento ni dependencias de Google Play Services / Firebase.
