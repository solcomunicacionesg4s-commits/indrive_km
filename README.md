# InDriveCalc

Aplicación Android nativa en Kotlin para estimar el valor por kilómetro de una oferta de inDrive en Colombia. La cápsula flotante obtiene texto de la ventana activa mediante `AccessibilityService`; no toma capturas ni pulsa controles.

## Compilar

Con JDK 17 y Android SDK instalado:

```bash
./gradlew assembleDebug
```

El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`. El workflow de GitHub Actions compila el APK y lo publica como artifact.

## Activar la cápsula

1. Abre InDriveCalc y concede **Mostrar sobre otras aplicaciones**.
2. Activa **InDriveCalc - lectura de pantalla** en los ajustes de Accesibilidad.
3. Vuelve a la aplicación y toca la cápsula `$/km` sobre la oferta. Arrástrala para cambiarla de posición.

La app suma los tramos visibles expresados en kilómetros y metros y divide el precio detectado en COP entre esa distancia total. Si se muestra dos veces la misma distancia de un tramo, evita contarla de nuevo; los tramos acompañados por su tiempo se reconocen por separado.

Para cerrar la cápsula, arrástrala hasta la zona roja que aparece durante el movimiento. Al cerrar la pantalla principal con Atrás, la cápsula también se oculta; al volver a abrir InDriveCalc se muestra de nuevo si los permisos siguen activos.
