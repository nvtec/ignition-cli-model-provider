🌐 **Español** | [English](README.en.md)

# Proveedor "Claude Subscription (CLI)" para Ignition 2027 Catalyst

Módulo gratuito para **Ignition 2027** que agrega a Catalyst un tipo de proveedor de modelos llamado **`Claude Subscription (CLI)`**.

Cada solicitud de Catalyst (*Diagnostic Summary*, ayuda en el Designer, *Agents*, etc.) se resuelve ejecutando `claude -p` localmente usando tu suscripción de Claude en lugar de una clave de API de pago.

> **Aviso:** Este es un proyecto comunitario independiente. No está afiliado, respaldado ni soportado oficialmente por Inductive Automation ni por Anthropic. Asegúrate de cumplir con los términos de servicio de tu suscripción de Claude al utilizarlo.

---

## Características

- **Sin clave de API:** utiliza la sesión de Claude Code (`claude auth login`) o un token generado con `claude setup-token`.
- **Integración nativa con Catalyst:** aparece como un tipo de proveedor más en `Connections → Catalyst → Model Providers`.
- **Soporte de texto e imágenes:** envía texto e imágenes codificadas en Base64 / *data URL* (PNG, JPEG, GIF y WebP, hasta 20 imágenes por solicitud y 5 MB por imagen). Por seguridad, los enlaces `http(s)` externos a imágenes **no** se descargan desde el gateway.
- **Soporte de *structured output* y *tools*:** compatible con respuestas JSON y llamadas a herramientas de Catalyst.

---

## Requisitos

- **Ignition `2027.2.0-beta4`** (o compatible) con el módulo **`Catalyst Core`** instalado.
- **Claude Code CLI** instalado en la computadora donde corre el gateway.
- Una cuenta de Claude con suscripción activa.

---

## Video: el módulo en uso

[![Video del módulo en uso en YouTube](https://img.youtube.com/vi/KtuQa-3cAR8/hqdefault.jpg)](https://youtu.be/KtuQa-3cAR8?t=1495)

▶ [Ver en YouTube (desde el minuto 24:55)](https://youtu.be/KtuQa-3cAR8?t=1495)

---

## Instalación y uso

### Paso 1: Instalar Claude Code (en la computadora del gateway)

**Windows (PowerShell, usuario normal):**

```powershell
irm https://claude.ai/install.ps1 | iex
```

Queda instalado normalmente en `C:\Users\<tu-usuario>\.local\bin\claude.exe`.

**Linux / macOS:**

Consulta la documentación oficial de instalación de Claude Code o verifica que el binario `claude` quede disponible en tu `PATH` (o en `~/.local/bin/claude`).

Después inicia sesión y comprueba el estado:

```bash
claude auth login
claude auth status
```

`claude auth login` abrirá el navegador para iniciar sesión con tu cuenta de Claude.

---

### Paso 2: Instalar el módulo en Ignition

1. Descarga el archivo `Claude-Subscription-Provider.modl` desde la sección **Releases** de este repositorio (o [compílalo tú mismo](#compilar-desde-el-código-fuente)).
2. En la interfaz web del gateway ve a **`Platform → Modules → Install`** y sube el archivo `.modl`.
3. El módulo viene firmado con un certificado autofirmado. Cuando el gateway muestre la pantalla de confianza del certificado, acéptalo. No hace falta modificar la configuración de seguridad del gateway.
4. Reinicia el gateway una vez para que Catalyst cargue el nuevo tipo de proveedor.

---

### Paso 3: Crear el proveedor en Catalyst

1. Ve a **`Connections → Catalyst → Model Providers → Create Model Provider`**.
2. Selecciona el tipo **`Claude Subscription (CLI)`** y asígnale un nombre (por ejemplo, `Claude`).

### Paso 4: Usarlo en Catalyst

1. Ve a **`Services → Catalyst → Settings`**.
2. En **Default Provider** elige tu proveedor `Claude` y en **Model** pon `sonnet` (u otro de tu lista).
3. Guarda los cambios y prueba un *Diagnostic Summary* (por ejemplo, en *Database Connections*).


## Solución de problemas

### Aparece `"Model provider unreachable"` o errores al responder

1. Revisa el log del gateway (`<ignition>/logs/wrapper.log`, en Windows normalmente `C:\Program Files\Inductive Automation\Ignition\logs\wrapper.log`) y busca `ClaudeSubscription`.
2. Al iniciar el proveedor, el módulo registra qué ejecutable usa y con qué credenciales:
   ```text
   Model provider 'Claude' runs <ruta-a-claude> with the Claude Code sign-in in <carpeta-de-perfil>
   ```
3. Según el mensaje:
   - **`Cannot run program` / `Couldn't start Claude Code`**: Claude Code no está instalado o el servicio no lo encuentra. Indica la ruta completa en **Claude program**.
   - **`no sign-in found`**: ejecuta `claude auth login` en la máquina del gateway o configura un **OAuth token** con `claude setup-token`.
   - **Sesión vencida / error de autenticación**: vuelve a ejecutar `claude auth login` (o genera un nuevo token con `claude setup-token`).
   - **Límite de uso alcanzado**: espera al reinicio indicado por Claude Code o revisa el uso de tu suscripción.
   - **Aviso sobre `.cmd` / `.bat` en Windows**: si instalaste Claude Code vía npm (`claude.cmd`), apunta **Claude program** al ejecutable nativo `claude.exe` para evitar restricciones de caracteres especiales en `cmd.exe`.

---

## Limitaciones y consideraciones

- Cada respuesta inicia un proceso `claude`, por lo que existe una latencia de unos segundos por solicitud.
- Solo se envían imágenes en formato Base64 / *data URL* (PNG, JPEG, GIF, WebP); los enlaces web externos a imágenes no se descargan.
- El consumo cuenta directamente contra los límites de tu suscripción de Claude.
- **Compatibilidad:** la versión actual solo se ha probado en Ignition `2027.2.0-beta4` (`requiredFrameworkVersion = 8`) y `com.inductiveautomation.catalyst.core`.

---

## Compilar desde el código fuente

Si haces un *fork* y quieres compilar el `.modl` por tu cuenta:

### Prerrequisitos de compilación

- **JDK 25** (el subproyecto `:core` compila con `--release 21` y `:module` / `verifier` con `--release 25`).
- **Gradle** instalado en tu sistema (este repositorio no incluye `gradlew`).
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
module/build/modl-out/Claude-Subscription-Provider.modl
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
| `-PkeyAlias="..."` | `KEY_ALIAS` | Alias de la llave dentro del keystore (por defecto: `claude-subscription`). |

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

