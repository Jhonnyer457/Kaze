<p align="center"><img src="docs/logo.png" width="160" alt="Logo de Kaze"></p>

<h1 align="center">Kaze 風</h1>

<p align="center">YouTube y YouTube Music en una app para Android. <i>Kaze</i> significa viento en japonés.</p>

Proyecto derivado **no oficial**. No está afiliado ni respaldado por los autores de
BloodyTube o Bloodym, ni por YouTube o Google.

## Créditos

- [BloodyTube](https://github.com/harshabuddala/bloodytube), de harshabuddala.
- [Bloodym](https://github.com/gusquadri/bloodym), de Gustavo Quadri, en el que se basa BloodyTube.

Licencia MIT: ver [LICENSE](LICENSE). Componentes de terceros: [THIRD-PARTY.md](THIRD-PARTY.md).

## Cambios respecto al original

- Solo Android: se quitaron las versiones de Mac, Linux y escritorio.
- Nombre, iconos y paquete propios (`com.kaze.app`).
- Las actualizaciones salen de las Releases de este repositorio.

## Estructura

- `android/`: app en Kotlin y Jetpack Compose.
- `packages/core`, `packages/innertube`, `packages/droid`: motor escrito en Blood.
- `fixtures/`: datos para las pruebas del motor.

## Publicar una versión

En GitHub: **Actions → Publicar Kaze → Run workflow**. Escribe la versión y las notas.
El APK firmado aparece en [Releases](https://github.com/Jhonnyer457/Kaze/releases).

Requiere los secrets `KEYSTORE_BASE64`, `KEY_ALIAS`, `STORE_PASSWORD` y `KEY_PASSWORD`.
Solo para teléfonos arm64 con Android 9 o superior.
