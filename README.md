<div align="center">

<img src="app/src/main/res/drawable-nodpi/telecom_icon.png" width="100" alt="Icono de Telecom">

# Telecom

**Evaluación de centros de datos y cuartos de telecomunicaciones del IMSS**

Aplicación Android para levantar una visita, registrar hallazgos y evidencias, y generar documentos desde el teléfono.

**42 preguntas · 8 secciones · Captura sin conexión**

[Ver las pantallas](#telecom-en-android) · [Compilar la APK](#compilar-la-apk) · [Usar el catálogo operativo](#catálogo-operativo)

</div>

## Telecom en Android

Capturas de la APK ejecutada en un emulador con Android 14. La edición de demostración usa una matrícula, un evaluador y una unidad ficticios.

| Inicio y borrador | Cuestionario en campo | Resumen de la visita |
| :---: | :---: | :---: |
| <img src="docs/capturas/inicio.png" width="225" alt="Inicio de Telecom con ciudades activas y acceso al borrador"> | <img src="docs/capturas/cuestionario.png" width="225" alt="Pregunta sobre el tipo de instalación, con unidad, cuarto, avance y la opción Rack seleccionada"> | <img src="docs/capturas/resumen.png" width="225" alt="Evaluación guardada con fecha, cantidad de respuestas y un hallazgo técnico"> |
| Selección de ciudades, nueva evaluación e historial. | Una pregunta por pantalla, con avance por sección y guardado de borrador. | Folio, observaciones, hallazgos, evidencias y exportación. |

## Una visita de principio a fin

1. Vincula la carpeta `Telecom` dentro de **Descargas**. Captura tu matrícula, nombre y ciudades.
2. Abre **Nueva evaluación**, busca la unidad y selecciona el cuarto. Telecom asigna el folio y la fecha de creación.
3. Responde el cuestionario. La app muestra las preguntas que aplican, valida las cantidades y conserva el avance del borrador.
4. Adjunta fotos con la cámara o el selector de Android. Revisa los hallazgos y guarda la evaluación.
5. Recupera el folio en **Historial**. Desde **Exportar**, genera el documento y, si lo eliges, abre el menú de compartir de Android.

Las ocho secciones cubren condiciones físicas, seguridad, control, infraestructura, equipos, telefonía, sistema eléctrico y respaldo, y observaciones.

## Archivos de trabajo

| Formato | Qué incluye |
| --- | --- |
| **Excel maestro** | Perfil, evaluaciones, respuestas, evidencias y hallazgos. Al vincular la misma carpeta, Telecom recupera el registro. |
| **PDF** | Reporte individual en tamaño carta con anexos de hallazgos, observaciones y fotos. El historial también genera un informe consolidado. |
| **Excel** | Evaluación individual o informe con los folios del filtro activo. |
| **ZIP** | Excel, PDF y las evidencias disponibles de los folios incluidos. **Archivos → Exportar historial** incluye todo el registro. |

La carpeta vinculada contiene `telecom_docs/Telecom_Evaluaciones.xlsx` y las subcarpetas para documentos y evidencias. El libro maestro es el archivo de trabajo de Telecom. Para editar datos en una hoja de cálculo, usa una copia exportada.

## Compilar la APK

Para compilar necesitas **JDK 17**, **Android SDK 36** y acceso a Google Maven y Maven Central. La app requiere **Android 8.0 o posterior**.

```powershell
git clone https://github.com/Israel8002/telecom_apk.git
cd telecom_apk
.\gradlew.bat :app:assembleDemoDebug
```

La APK de demostración queda en `app/build/outputs/apk/demo/debug/app-demo-debug.apk`. También puedes abrir el proyecto en Android Studio y ejecutar la variante `demoDebug`.

### Catálogo operativo

La variante operativa usa el catálogo local de la institución. Mantén la carpeta original fuera del repositorio. El importador requiere Node.js y genera el recurso local excluido de Git.

```powershell
node tools/import-catalog.mjs "..\catalogs"
.\gradlew.bat :app:assembleOperativoDebug
```

Cambia `..\catalogs` por la ubicación de tus catálogos. La APK de pruebas queda en `app/build/outputs/apk/operativo/debug/app-operativo-debug.apk`.

El proyecto usa Kotlin, Jetpack Compose y el selector de archivos de Android. Las APK de esta etapa están firmadas para depuración. La distribución institucional requiere una firma de producción.
