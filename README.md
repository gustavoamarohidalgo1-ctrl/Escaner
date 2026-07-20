# Ventas del Día

Aplicación Android para registrar las ventas del día en el celular.

## Flujo

1. La aplicación abre directamente en **Ventas de hoy**, con el total del día y el detalle de cada venta.
2. `Venta manual` registra una venta pidiendo únicamente nombre y precio.
3. Cada venta guardada aparece en el historial del día y suma al total. El historial del día se reinicia solo cada día; los productos recordados no.
4. Al escribir el nombre, a partir de 3 letras coincidentes aparecen sugerencias de productos ya vendidos: tocando una se completa el nombre y el precio. Si el nombre ya existe, el precio se autocompleta con el último usado (siempre se puede cambiar a mano).
5. El botón 📦 de la barra superior abre **Productos**: la lista de productos recordados con su precio. Tocando uno se puede editar su nombre y su precio.
6. Una venta se puede eliminar con su ícono de papelera, previa confirmación. Eliminar una venta no borra el producto recordado.
7. `Enviar por WhatsApp` genera un PDF con el resumen del día para compartirlo.

Todas las ventas y el catálogo de productos se guardan localmente en el teléfono con Room. La aplicación no necesita internet.

## Abrir y ejecutar

- Abrir esta carpeta con Android Studio.
- Esperar a que Gradle termine de sincronizar.
- Conectar un celular Android con depuración USB o elegir un emulador.
- Pulsar **Run**.

## Actualizar desde una versión anterior

Instala la nueva versión **encima** de la anterior, sin desinstalar: Android conserva los datos si la firma es la misma y Room migra la base automáticamente (las ventas no se tocan). Desde la versión 2.3, además, el catálogo de productos se siembra con lo que ya vendiste: cada producto queda recordado con el precio de su venta más reciente.

**Nunca desinstales la app antes de actualizar**: desinstalar borra todas las ventas.
