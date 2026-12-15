# Home Assistant Android — Edición WireGuard

Este repositorio (`alberFdezBell/home-assistant-wireguard`) mantiene un fork privado de la aplicación oficial de Home Assistant para Android (variante `minimal`, sin dependencias de Google Play Services) con un cliente **WireGuard embebido** por servidor, almacenamiento cifrado mediante **Android Keystore**, conmutación automática inteligente (Wi-Fi local ↔ datos móviles / Wi-Fi externo) y compilación + publicación automática por GitHub Actions.

---

## 1. Cómo instalar y actualizar la app sin perder datos

1. Descarga el archivo `.apk` desde la última **Release** de GitHub (o directamente desde el enlace recibido por Telegram).
2. En tu teléfono Android, abre el `.apk` y permite la instalación desde esa fuente si el sistema te lo pide.
3. **Actualizaciones futuras:** Todas las compilaciones automáticas (tanto las sincronizaciones semanales con `upstream` como tus versiones personalizadas) se firman con **la misma clave (`release.keystore` / `SIGNING_KEY_BASE64`)**.
   - Gracias a que la firma criptográfica es idéntica, Android permite **instalar el nuevo APK encima del anterior** conservando tus servidores, sesión, preferencias y configuraciones WireGuard cifradas sin tener que desinstalar ni reconfigurar nada.

---

## 2. Cómo configurar un servidor y escanear el QR de WireGuard

1. Abre la app y ve a **Ajustes → Aplicación complementaria → [Tu servidor]**.
2. Pulsa en **VPN Connection (WireGuard)** (*Conexión VPN (WireGuard)*).
3. Pulsa **Scan WireGuard QR** (*Escanear QR de WireGuard*) y apunta la cámara al código QR de tu servidor WireGuard (o pulsa **Paste .conf text** para pegarlo manualmente).
   - La app valida la sintaxis del `.conf` y guarda la configuración cifrada en disco usando **Android Keystore (`AES256_GCM`)**. La pantalla bloquea capturas (`FLAG_SECURE`) y oculta la `PrivateKey`.
4. Comprueba los campos de URL:
   - **URL to open over VPN:** URL interna de tu Home Assistant accesible a través del túnel (ej. `http://192.168.1.50:8123` o `http://10.8.0.1:8123`).
   - **Local home network URL:** URL local directa cuando estás en la Wi-Fi de casa (ej. `http://192.168.1.50:8123`).
5. Activa el interruptor **Automatic WireGuard VPN**. La primera vez Android te pedirá permiso para crear conexiones VPN (`VpnService.prepare`); acéptalo una sola vez.

---

## 3. Cómo añadir o quitar destinatarios de Telegram

El bot lee la lista de destinatarios desde el secreto `TELEGRAM_CHAT_IDS` (IDs separados por comas, compatible con usuarios individuales, grupos y canales).

### Obtener un `chat_id`
1. **Usuario individual:** Escribe `/start` al bot `@userinfobot` (o `@RawDataBot`) en Telegram; te responderá con tu `Id` numérico (ej. `123456789`).
2. **Grupo o canal:** Añade tu bot al grupo/canal, envía un mensaje y consulta `https://api.telegram.org/bot<TU_TOKEN>/getUpdates` o usa `@RawDataBot` (los grupos/supergrupos suelen empezar por `-100...`, ej. `-100987654321`).

### Actualizar `TELEGRAM_CHAT_IDS` en 30 segundos
Ejecuta en tu terminal (sin espacios alrededor de la coma o con espacios, el workflow los limpia):
```bash
gh secret set TELEGRAM_CHAT_IDS --repo alberFdezBell/home-assistant-wireguard
```
Pega la nueva lista separada por comas (ejemplo: `123456789,-100987654321,555444333`) y pulsa `Enter`. No hace falta tocar ningún archivo del repositorio.

---

## 4. Cómo publicar una versión nueva o sincronizar manualmente

### Publicar una versión cuando hagas cambios propios
Haz commit de tus cambios en `main`, crea un tag que termine en `-custom` o `-wg` y súbelo:
```bash
git tag v2026.12.1-custom
git push origin main --tags
```
El workflow `.github/workflows/custom-release-build.yml` compilará `minimalRelease`, firmará el APK con `SIGNING_KEY_BASE64`, publicará la GitHub Release y notificará por Telegram a todos los `TELEGRAM_CHAT_IDS`.

### Lanzar una sincronización manual con Home Assistant oficial
Además de ejecutarse cada lunes a las 04:00 UTC, puedes lanzarla manualmente desde la terminal:
```bash
gh workflow run weekly-upstream-sync.yml --repo alberFdezBell/home-assistant-wireguard
```
O desde la pestaña **Actions → Weekly Upstream Sync & Release → Run workflow** en GitHub.

---

## 5. Cómo resolver un conflicto de rebase si llega una alerta

Si el workflow semanal envía un aviso de conflicto por Telegram, significa que `upstream/main` modificó las mismas líneas en alguno de los pocos archivos con *hooks* (normalmente `ServerSettingsFragment.kt`, `FrontendViewModel.kt`, `FrontendScreen.kt`, `FrontendUrlManager.kt` o `libs.versions.toml`).

Pasos para resolverlo en local:
1. Actualiza tu rama local y descarga `upstream`:
   ```bash
   git fetch origin
   git fetch upstream main
   git checkout main
   git reset --hard origin/main
   ```
2. Inicia el rebase sobre `upstream/main`:
   ```bash
   git rebase upstream/main
   ```
3. Git se detendrá en el archivo en conflicto. Ábrelo, conserva tanto los cambios de `upstream` como nuestro *hook* de 1-3 líneas de `wireguard`, y guarda.
4. Marca el archivo como resuelto y continúa el rebase:
   ```bash
   git add <archivo-resuelto>
   git rebase --continue
   ```
5. Verifica que compila la variante `minimal`:
   ```bash
   ./gradlew :app:assembleMinimalDebug
   ```
6. Sube la rama rebasada y dispara el workflow para generar la Release:
   ```bash
   git push --force-with-lease origin main
   gh workflow run weekly-upstream-sync.yml --repo alberFdezBell/home-assistant-wireguard
   ```
