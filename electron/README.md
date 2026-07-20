# Ventas del Día — Electron

Versión de escritorio con Electron (Chromium + Node) de la aplicación para registrar las ventas del día. Toda la lógica de negocio, los textos y el diseño visual están portados de la implementación Kotlin (módulos `app/` y `desktop/`).

## Flujo

1. La aplicación abre directamente en **Ventas de hoy**, con el total del día y el detalle de cada venta.
2. `Venta manual` registra una venta pidiendo únicamente nombre y precio.
3. Cada venta guardada aparece en el historial del día y suma al total. El historial del día se reinicia solo cada día; los productos recordados no.
4. Al escribir el nombre, a partir de 3 letras coincidentes aparecen sugerencias de productos ya vendidos: tocando una se completa el nombre y el precio. Si el nombre ya existe, el precio se autocompleta con el último usado (siempre se puede cambiar a mano).
5. El botón 📦 de la barra superior abre **Productos**: la lista de productos recordados con su precio. Tocando uno se puede editar su nombre y su precio (Escape o la flecha vuelve a Ventas de hoy).
6. Una venta se puede eliminar con su ícono de papelera, previa confirmación. Eliminar una venta no borra el producto recordado.
7. `Enviar por WhatsApp` genera un PDF con el resumen del día y lo revela en el Finder para compartirlo.

## Requisitos

- Node.js y npm.

## Comandos

```bash
npm install   # instala las dependencias
npm start     # abre la aplicación
npm test      # corre las pruebas con el runner de Node (node --test)
npm run dist  # empaqueta la app para macOS (arm64) en dist/
```

## Dónde viven los datos

Todo se guarda localmente; la aplicación no necesita internet.

- Base de datos SQLite: `~/Library/Application Support/EscanerDeVentas/escaner_ventas.db`. Es la misma ruta y el mismo esquema (versión 3) que usa la app de escritorio Compose, así que ambas comparten los datos; una base copiada del teléfono también abre igual.
- Reportes PDF: `~/Library/Application Support/EscanerDeVentas/share/` (se limpia en cada generación).

## Estructura

- `main/`: proceso principal — ventana, IPC, base de datos con sql.js (`database.js`, `repository.js`) y el PDF con pdf-lib (`pdf.js`).
- `preload.js`: puente mínimo (`contextBridge`) entre el renderer y el main.
- `renderer/`: interfaz en HTML/CSS/JS puro, sin frameworks ni bundler.
- `shared/`: lógica pura compartida entre la interfaz y las pruebas (dinero, claves normalizadas, sugerencias, fechas y resumen diario).
- `test/`: pruebas con `node --test`, espejo de la suite de escritorio.
- `build/`: ícono de la app (moneda "S/"): `icon.png` (1024 px, lo convierte electron-builder) y el `icon.iconset/` de origen.
- `tools/make_icon.py`: regenera el iconset (requiere Pillow; `iconutil` falla en esta máquina, por eso se empaqueta desde el PNG).
