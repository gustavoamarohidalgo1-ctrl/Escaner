# Ventas del Día

Aplicación Android para registrar las ventas del día en el celular.

## Flujo

1. La aplicación abre directamente en **Ventas de hoy**, con el total del día y el detalle de cada venta.
2. `Venta manual` registra una venta pidiendo únicamente nombre y precio.
3. Cada venta guardada aparece en el historial del día y suma al total.
4. Una venta se puede eliminar con su ícono de papelera, previa confirmación.
5. `Enviar por WhatsApp` genera un PDF con el resumen del día para compartirlo.

Todas las ventas se guardan localmente en el teléfono con Room. La aplicación no necesita internet.

## Abrir y ejecutar

- Abrir esta carpeta con Android Studio.
- Esperar a que Gradle termine de sincronizar.
- Conectar un celular Android con depuración USB o elegir un emulador.
- Pulsar **Run**.
