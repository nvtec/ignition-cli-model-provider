🌐 **Español** | [English](README.en.md)

# CLI Model Provider para Ignition 2027 Catalyst

> **Gratuito y hecho para la comunidad de Ignition.** El módulo se ejecuta por completo en tu propio gateway. Si pegas un token en el proveedor, Ignition lo guarda cifrado en tu gateway y nunca se envía al desarrollador del módulo. Claude Code se conecta directamente a Anthropic con tu propia cuenta.

Módulo para **Ignition 2027** que agrega a Catalyst un tipo de proveedor de modelos llamado **`CLI Model Provider`**.

Cada solicitud de Catalyst (*Diagnostic Summary*, ayuda en el Designer, *Agents*, etc.) se resuelve ejecutando `claude -p` localmente usando tu suscripción de Claude en lugar de una clave de API de pago.

> **Aviso:** Este es un proyecto comunitario independiente. No está afiliado, respaldado ni soportado oficialmente por Inductive Automation ni por Anthropic. Asegúrate de cumplir con los términos de servicio de tu suscripción de Claude al utilizarlo, incluidas las [condiciones de uso de credenciales de Claude Code](https://code.claude.com/docs/en/legal-and-compliance).

> **Solo para desarrollo:** este módulo es gratuito y está pensado para entornos de desarrollo y pruebas. **No lo uses en producción.** Lee también la [advertencia de seguridad](#advertencia-de-seguridad-claude-program) sobre el campo **Claude program**.

---

## Características

- **Sin clave de API:** utiliza la sesión de Claude Code (`claude auth login`) o un token generado con `claude setup-token`.
- **Integración nativa con Catalyst:** aparece como un tipo de proveedor más en `Connections → Catalyst → Model Providers`.
- **Soporte de texto e imágenes:** envía texto e imágenes codificadas en Base64 / *data URL* (PNG, JPEG, GIF y WebP, hasta 20 imágenes por solicitud y 5 MB por imagen). Por seguridad, los enlaces `http(s)` externos a imágenes **no** se descargan desde el gateway.
- **Soporte de *structured output* y *tools*:** compatible con respuestas JSON y llamadas a herramientas de Catalyst.

---

## Requisitos

- **Ignition `2027.2.0-beta4`** (o compatible) con el módulo **`Catalyst Core`** instalado.
- **Claude Code CLI** instalado en la computadora (Windows, Linux o macOS) o en la imagen de Docker donde corre el gateway.
- Una cuenta de Claude con suscripción activa. El plan gratuito no incluye Claude Code.
- Salida a internet por HTTPS desde el gateway.

---

## Video: el módulo en uso

[![Video del módulo en uso en YouTube](https://img.youtube.com/vi/KtuQa-3cAR8/hqdefault.jpg)](https://youtu.be/KtuQa-3cAR8?t=1495)

▶ [Ver en YouTube (desde el minuto 24:55)](https://youtu.be/KtuQa-3cAR8?t=1495)

---

## Instalación y uso

| Tu gateway corre en | Dónde conviene instalar `claude` | Cómo autenticarlo |
| --- | --- | --- |
| **Windows** | `C:\Users\<tu-usuario>\.local\bin\claude.exe` | Sesión de Claude Code (lo más simple) o token |
| **Linux** | `/usr/bin/claude` o `/usr/local/bin/claude` | **Token** |
| **macOS** | `/opt/homebrew/bin/claude` o `/usr/local/bin/claude` | **Token** |
| **Docker** | Dentro de la imagen de Ignition | **Token** (consulta [Ignition en Docker](#ignition-en-docker)) |

### Paso 1: Instalar Claude Code (en la computadora del gateway)

La guía oficial de Anthropic explica cómo instalarlo en cada sistema y se mantiene actualizada: **[Instalar Claude Code](https://code.claude.com/docs/en/setup)** (en inglés). A continuación se indica solo lo que cambia al usarlo con Ignition.

> **Importante:** el gateway suele correr como servicio, con una cuenta distinta a la tuya. No basta con que `claude` funcione en tu terminal: la cuenta del servicio también debe poder ejecutarlo.

#### Windows

En PowerShell, con tu usuario normal:

```powershell
irm https://claude.ai/install.ps1 | iex
```

Abre una terminal nueva y compruébalo:

```powershell
claude --version
```

Queda instalado normalmente en `C:\Users\<tu-usuario>\.local\bin\claude.exe`, y el módulo lo busca ahí.

#### Linux

Usa el [paquete `apt`, `dnf` o `apk`](https://code.claude.com/docs/en/setup#install-with-linux-package-managers) de la guía oficial, que lo instala para todo el sistema.

Si ya lo instalaste con el instalador nativo, quedó en `~/.local/bin/claude`, dentro de tu carpeta personal, donde el servicio de Ignition normalmente no puede entrar. Cópialo a una ruta del sistema:

```bash
sudo install -m 755 "$(readlink -f ~/.local/bin/claude)" /usr/local/bin/claude
```

Esa copia no se actualiza sola: repite el comando cuando actualices Claude Code.

Comprueba que la cuenta del servicio puede ejecutarlo. La primera línea muestra con qué usuario corre Ignition; úsalo en la segunda:

```bash
ps -eo user,args | grep -i [i]gnition
sudo -u <usuario-de-ignition> claude --version
```

#### macOS

Con [Homebrew](https://brew.sh):

```bash
brew install --cask claude-code
```

También puedes usar el instalador nativo de la guía oficial. En ambos casos, obtén la ruta por si necesitas escribirla en el Paso 4:

```bash
command -v claude
```

---

### Paso 2: Autenticar Claude Code

Elige **una** de las dos opciones.

#### Opción A: token OAuth (recomendada en Linux, macOS y Docker)

Es un token de larga duración vinculado a tu suscripción de Claude. **No es una clave de API** y [dura un año](https://code.claude.com/docs/en/authentication#generate-a-long-lived-token). Requiere un plan Pro, Max, Ultra, Team o Enterprise.

1. En cualquier computadora con navegador y Claude Code instalado (no tiene que ser la del gateway), abre una terminal y ejecuta:

   ```bash
   claude setup-token
   ```

2. Se abre el navegador. Inicia sesión con tu cuenta de Claude y autoriza el acceso.
3. Vuelve a la terminal y copia el token completo, sin espacios ni saltos de línea. Claude Code **no lo guarda**: si lo pierdes, genera otro.
4. Pégalo en el campo **OAuth token** del proveedor, en el [Paso 4](#paso-4-crear-el-proveedor-en-catalyst).

> **Trátalo como una contraseña.** Quien lo tenga puede consumir tu suscripción. No lo subas a un repositorio ni lo compartas en capturas de pantalla.

Anota la fecha en que lo creaste. Antes de que cumpla un año, ejecuta de nuevo `claude setup-token` y reemplázalo en el proveedor.

#### Opción B: sesión de Claude Code (lo más simple en Windows)

En la computadora del gateway, con el usuario que instaló Claude Code:

```bash
claude auth login
claude auth status
```

`claude auth login` abre el navegador para iniciar sesión. Después deja vacío el campo **OAuth token**: el módulo busca esa sesión.

- **Windows:** cuando el servicio de Ignition corre como *Sistema local*, el módulo puede usar la sesión de tu usuario.
- **Linux:** solo funciona si Ignition corre con el mismo usuario que inició sesión, porque el archivo de credenciales es privado.
- **macOS:** la sesión se guarda normalmente en el Llavero (*Keychain*) de tu usuario, y es probable que un gateway que corre con otra cuenta no pueda usarla.

La sesión también vence. Cuando eso ocurra, repite `claude auth login`.

---

### Paso 3: Instalar el módulo en Ignition

1. Descarga el archivo `.modl` más reciente desde la sección **Releases** de este repositorio (o [compílalo tú mismo](#compilar-desde-el-código-fuente)).
2. En la interfaz web del gateway ve a **`Platform → Modules → Install`** y sube el archivo `.modl`.
3. El módulo viene firmado con un certificado autofirmado. Cuando el gateway muestre la pantalla de confianza del certificado, acéptalo. No hace falta modificar la configuración de seguridad del gateway.
4. Reinicia el gateway una vez para que Catalyst cargue el nuevo tipo de proveedor.

---

### Paso 4: Crear el proveedor en Catalyst

1. Ve a **`Connections → Catalyst → Model Providers → Create Model Provider`**.
2. Selecciona el tipo **`CLI Model Provider`** y asígnale un nombre (por ejemplo, `Claude`).
3. Completa la sección **Claude Code**:

   | Campo | Qué poner |
   | --- | --- |
   | **Claude program** | Déjalo vacío para que el módulo encuentre `claude`. Si no lo encuentra, escribe la ruta completa **en la computadora del gateway**, no en la que usas para abrir la página. |
   | **OAuth token** | Si usas token, elige **Embedded** y pégalo; Ignition lo guarda cifrado. Si tienes un *Secret Provider*, puedes usar **Referenced**. Si usas la sesión de Claude Code, déjalo en **None**. |

   Ejemplos de **Claude program**:

   - Windows: `C:\Users\<tu-usuario>\.local\bin\claude.exe`
   - Linux: `/usr/local/bin/claude`
   - macOS: `/opt/homebrew/bin/claude`

4. Guarda los cambios.

#### Advertencia de seguridad: Claude program

> **El gateway ejecuta el programa que indiques en este campo.** El módulo solo comprueba que el nombre termine en `claude`, `claude.exe` o `claude.cmd`; **no verifica que sea el Claude Code auténtico**. Otro programa con ese nombre se ejecutaría con los permisos del servicio de Ignition y recibiría el **OAuth token** configurado y el contenido de las solicitudes de Catalyst.

Para que esto ocurra, alguien tendría que poder editar el proveedor y tener ese programa en la computadora del gateway. Para reducir el riesgo:

- Deja el campo vacío si el módulo encuentra `claude` por sí solo. Si lo completas, usa únicamente la ruta de un Claude Code instalado desde las fuentes oficiales.
- Limita quién puede editar la configuración del gateway.
- Protege el archivo y su carpeta para que solo personas de confianza puedan reemplazarlo.
- Ejecuta el servicio de Ignition con una cuenta sin privilegios de administrador. En Windows, esa cuenta quizá no pueda leer la sesión de tu usuario; en ese caso, usa un token.

---

### Paso 5: Usarlo en Catalyst

1. Ve a **`Services → Catalyst → Settings`**.
2. En **Default Provider** elige tu proveedor `Claude` y en **Model** pon `sonnet` (u otro de tu lista).
3. Guarda los cambios y prueba un *Diagnostic Summary* (por ejemplo, en *Database Connections*).

---

## Ignition en Docker

Un contenedor no ve los programas ni la sesión del host, y el `claude` de Windows o macOS no funciona dentro de un contenedor Linux. La solución es incluir Claude Code en la imagen y autenticarlo con un token.

**1. Crea un `Dockerfile`** basado en la imagen oficial de Ignition:

```dockerfile
ARG IGNITION_VERSION
FROM inductiveautomation/ignition:${IGNITION_VERSION}

USER root
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl \
 && install -d -m 0755 /etc/apt/keyrings \
 && curl -fsSL https://downloads.claude.ai/keys/claude-code.asc -o /etc/apt/keyrings/claude-code.asc \
 && echo "deb [signed-by=/etc/apt/keyrings/claude-code.asc] https://downloads.claude.ai/claude-code/apt/stable stable main" \
      > /etc/apt/sources.list.d/claude-code.list \
 && apt-get update \
 && apt-get install -y claude-code \
 && rm -rf /var/lib/apt/lists/*
USER ignition

# Detiene la construcción si el usuario de Ignition no puede ejecutar claude
RUN claude --version
```

**2. Crea un `docker-compose.yml`** en la misma carpeta:

```yaml
services:
  gateway:
    build:
      context: .
      args:
        IGNITION_VERSION: "<etiqueta-de-ignition-2027>"
    ports:
      - "8088:8088"
    volumes:
      - gw-data:/usr/local/bin/ignition/data

volumes:
  gw-data:
```

Reemplaza `<etiqueta-de-ignition-2027>` por una [etiqueta de la imagen oficial](https://hub.docker.com/r/inductiveautomation/ignition/tags) (recomendada 2027.2.0-beta4) compatible con el módulo. Si ya tienes un `compose`, basta con cambiar `image:` por el bloque `build:`. Conserva el volumen de datos: ahí se guardan el módulo y la configuración.

**3. Construye e inicia el gateway:**

```bash
docker compose up -d --build
docker compose exec gateway claude --version
```

**4. Continúa con el [Paso 3](#paso-3-instalar-el-módulo-en-ignition).** Obtén el token en tu computadora con `claude setup-token`, pégalo en **OAuth token** y deja **Claude program** vacío.

Para actualizar Claude Code, reconstruye la imagen:

```bash
docker compose build --no-cache
docker compose up -d
```

<details>
<summary>Alternativa: pasar el token como variable de entorno</summary>

Si **OAuth token** está vacío, el módulo usa la variable `CLAUDE_CODE_OAUTH_TOKEN` del gateway. Con un archivo `.env`, agrega esto al servicio:

```yaml
    environment:
      CLAUDE_CODE_OAUTH_TOKEN: ${CLAUDE_CODE_OAUTH_TOKEN}
```

El valor queda visible para quien pueda ejecutar `docker inspect`, así que se recomienda el campo del proveedor.

</details>

---

## Solución de problemas

### Aparece `"Model provider unreachable"` o errores al responder

1. Revisa el log del gateway y busca `CliModelProvider`:
   - **Windows:** normalmente `C:\Program Files\Inductive Automation\Ignition\logs\wrapper.log`
   - **Linux y macOS:** `<ignition>/logs/wrapper.log`
   - **Docker:** `docker compose logs gateway`
2. Al iniciar el proveedor, el módulo registra qué ejecutable usa y con qué credenciales. Por ejemplo:
   ```text
   Model provider 'Claude' runs /usr/local/bin/claude with a setup-token
   ```
3. Según el mensaje:

   | Mensaje | Qué hacer |
   | --- | --- |
   | `Cannot run program` / `Couldn't start Claude Code` | Claude Code no está instalado o la cuenta del servicio no puede ejecutarlo. Revisa el [Paso 1](#paso-1-instalar-claude-code-en-la-computadora-del-gateway) o escribe la ruta completa en **Claude program**. |
   | `no sign-in found` / `no sign-in file found` | No hay token ni sesión que el gateway pueda leer. Genera un token y pégalo en **OAuth token**. |
   | `Claude Code isn't signed in or its sign-in expired` | El token o la sesión no es válido o venció. Genera otro token (cópialo completo) o repite `claude auth login`. |
   | `has reached its usage limit` | Espera al reinicio indicado o revisa el uso de tu suscripción. |
   | `Refused to pass ... to a batch file` | En Windows, instalaste Claude Code con npm (`claude.cmd`). Apunta **Claude program** al ejecutable nativo `claude.exe`. |

### No aparecen los campos **Claude program** y **OAuth token**

Comprueba en **`Platform → Modules`** que tienes la versión **1.0.8** o posterior y reinicia el gateway después de actualizar.

### `claude` funciona en mi terminal, pero no en Ignition

El servicio corre con otra cuenta. En Linux, comprueba el comando `sudo -u <usuario-de-ignition> claude --version` del Paso 1. También asegúrate de que el gateway tenga salida a internet por HTTPS; si usa un *proxy* o *firewall*, consulta los [requisitos de red de Claude Code](https://code.claude.com/docs/en/network-config).

---

## Limitaciones y consideraciones

- Cada respuesta inicia un proceso `claude`, por lo que existe una latencia de unos segundos por solicitud.
- Solo se envían imágenes en formato Base64 / *data URL* (PNG, JPEG, GIF, WebP); los enlaces web externos a imágenes no se descargan.
- El consumo cuenta directamente contra los límites de tu suscripción de Claude.
- **Compatibilidad:** la versión actual solo se ha probado en Ignition `2027.2.0-beta4` (`requiredFrameworkVersion = 8`) y `com.inductiveautomation.catalyst.core`. El uso en un gateway real con Linux o macOS todavía no se ha confirmado; si lo pruebas, comparte el resultado en *Issues*.

---

## Compilar desde el código fuente

Si haces un *fork* y quieres compilar el `.modl` por tu cuenta:

### Prerrequisitos de compilación

- **JDK 25** (el subproyecto `:core` compila con `--release 21` y `:module` / `verifier` con `--release 25`).
- **Gradle 9.1 o posterior** (compatible con JDK 25) instalado en tu sistema (este repositorio no incluye `gradlew`).
- **Ignition 2027** instalado localmente con el módulo **`Catalyst Core`** (`user-lib/modules/Catalyst Core-module.modl`). El build compila directamente contra los JARs de esa instalación (`lib/core/common`, `lib/core/gateway` y `Catalyst Core-module.modl`), sin necesidad de descargar un SDK adicional.

> Para documentación general sobre desarrollo y firma de módulos en Ignition, consulta la [documentación oficial del Ignition SDK de Inductive Automation](https://docs.inductiveautomation.com/) y el repositorio [ignition-sdk-examples](https://github.com/inductiveautomation/ignition-sdk-examples).

### Compilar, firmar y verificar

Desde la raíz del repositorio:

```bash
gradle :module:build
```

O para copiar automáticamente el resultado a `dist/`:

```bash
gradle distModule
```

El archivo firmado se genera en:

```text
module/build/modl-out/CLI-Model-Provider.modl
```

La tarea `:module:verifyModl` valida el `.modl` generado usando el propio verificador de firmas de Ignition (`ModuleUtil.verifyModuleSignatures`) y comprueba que la copia sin firmar sea rechazada.

### Propiedades configurables (Gradle o variables de entorno)

Puedes personalizar la ruta de Ignition y el certificado de firma sin modificar `module/build.gradle`:

| Propiedad Gradle | Variable de entorno | Uso |
| --- | --- | --- |
| `-PignitionHome="..."` | `IGNITION_HOME` | Ruta de instalación de Ignition 2027 (por defecto: `C:/Program Files/Inductive Automation/Ignition` en Windows, `/Applications/Ignition` en macOS, `/usr/local/bin/ignition` en Linux). |
| `-PsigningOrganization="..."` | `SIGNING_ORGANIZATION` | Nombre común (`CN`) y organización (`O`) del certificado autofirmado mostrado al instalar el módulo. |
| `-PkeystoreFile="..."` | `KEYSTORE_FILE` | Ruta a un archivo `.p12` propio para firmar el módulo. |
| `-PkeystorePassword="..."` | `KEYSTORE_PASSWORD` | Contraseña del keystore `.p12` (cámbiala para releases propios). |
| `-PkeyAlias="..."` | `KEY_ALIAS` | Alias de la llave dentro del keystore (por defecto: `cli-model-provider`). |

Ejemplo:

```bash
gradle :module:build -PignitionHome="C:/Program Files/Inductive Automation/Ignition" -PsigningOrganization="Mi Organizacion" -PkeystorePassword="mi-password-seguro"
```

### Nota importante sobre la firma del módulo

- En la primera compilación, la tarea `signingKey` genera un archivo `.p12` autofirmado dentro de `module/signing/`.
- **Nunca subas archivos `.p12` ni contraseñas reales a un repositorio público** (ya están excluidos en `.gitignore`).
- Si vas a publicar actualizaciones de tu propio *fork*, **conserva una copia privada de tu `.p12`** para seguir firmando nuevas versiones con el mismo certificado y que Ignition las reconozca como actualización del mismo módulo.

---

## Estructura del proyecto

```text
├── settings.gradle
├── build.gradle              # Tarea auxiliar distModule
├── core/                     # Lógica base: ejecución de claude -p, modelos, límites, imágenes y bridge HTTP opcional
└── module/                   # Integración con Ignition 2027 Catalyst (GatewayHook, ExtensionPoint, ChatModel)
    ├── src/main/             # Código y recursos del módulo (.modl)
    └── src/verifier/         # Verificador de firmas contra el gateway local
```

---

## Licencia

Distribuido bajo la licencia **MIT**. Consulta el archivo [`LICENSE`](LICENSE) para más detalles.

