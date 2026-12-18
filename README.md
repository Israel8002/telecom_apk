<div align="center">

<img src="app/src/main/res/drawable-nodpi/telecom_icon.png" width="100" alt="Icono de Telecom">

# Telecom

**Evaluación de centros de datos y cuartos de telecomunicaciones del IMSS**

Aplicación Android para levantar una visita, registrar hallazgos y evidencias, y generar documentos desde el teléfono.

**42 preguntas · 8 secciones · Captura sin conexión**

[Descargar Telecom 1.1.5](https://github.com/Israel8002/telecom_apk/releases/tag/v1.1.5) · [Ver las pantallas](#telecom-en-android) · [Compilar la APK](#compilar-la-apk) · [Usar el catálogo operativo](#catálogo-operativo)

</div>

## Telecom en Android

Capturas de la APK ejecutada en un emulador con Android 14. La edición de demostración usa una matrícula, un evaluador y una unidad ficticios.

| Inicio y borrador | Cuestionario en campo | Resumen de la visita |
| :---: | :---: | :---: |
| <img src="docs/capturas/inicio.png" width="225" alt="Inicio de Telecom con acceso a una nueva evaluación y al borrador"> | <img src="docs/capturas/cuestionario.png" width="225" alt="Pregunta sobre el tipo de instalación, con unidad, cuarto, avance y la opción Rack seleccionada"> | <img src="docs/capturas/resumen.png" width="225" alt="Evaluación guardada con fecha, cantidad de respuestas y un hallazgo técnico"> |
| Nueva evaluación, borrador e historial. | Una pregunta por pantalla, con avance por sección y guardado de borrador. | Folio, observaciones, hallazgos, evidencias y exportación. |

## Una visita de principio a fin

1. Vincula la carpeta `Telecom` dentro de **Descargas**. Captura tu matrícula numérica, nombre y ciudades.
2. Abre **Nueva evaluación**, busca la unidad y selecciona el cuarto. Telecom asigna el folio y la fecha de creación.
3. Responde el cuestionario. La app muestra las preguntas que aplican, valida las cantidades y conserva el avance del borrador.
4. Adjunta fotos con la cámara o el selector de Android. Las nuevas evidencias reciben un nombre numerado con el cuarto y la fecha de captura. Revisa los hallazgos y guarda la evaluación.
5. Recupera el folio en **Historial**. En **Editar**, selecciona una pregunta y toca **Guardar edición** para volver al resumen.
6. Usa **Generar Documentación Completa**, captura los destinatarios y genera el oficio, reporte de evaluación y reporte fotográfico en un solo PDF. Desde el visor puedes abrir WhatsApp, correo o el sistema de impresión de Android. **Exportar** permite recuperar los formatos individuales. Los archivos quedan junto al estado **Finalizada** y en **Archivos por unidad**.

Las ocho secciones cubren condiciones físicas, seguridad, control, infraestructura, equipos, telefonía, sistema eléctrico y respaldo, y observaciones.

## Archivos de trabajo

| Formato | Qué incluye |
| --- | --- |
| **Excel maestro** | Perfil, evaluaciones, respuestas, evidencias y hallazgos. Al vincular la misma carpeta, Telecom recupera el registro. |
| **PDF** | Evaluación de una página carta con las preguntas aplicables. El reporte fotográfico comienza en la página dos y presenta hasta cuatro fotos por página. El historial también genera un informe consolidado. |
| **Documentación completa PDF** | Oficio de dos o tres destinatarios con hallazgos en dos columnas, evaluación y reporte fotográfico en un solo archivo. |
| **Excel** | Evaluación individual o informe con los folios del filtro activo. |
| **ZIP** | Excel, PDF y las evidencias disponibles de los folios incluidos. **Archivos → Exportar historial** incluye todo el registro. |

El folio visible combina el ID, el nombre de la unidad y la fecha, como `22_OOADBC_17122026`. La referencia `EVA-AAAAMMDD-HHMMSS` distingue los archivos de la visita. Por ejemplo, `Reporte_EVA-20260925-142643_CENTRODEMEZCLASUMAA36_MDF.pdf` contiene la evaluación y las fotografías en un solo archivo.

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

La variante `operativo` incluye el catálogo de unidades y cuartos de la aplicación. Para actualizarlo con los catálogos originales, ejecuta el importador con Node.js.

```powershell
node tools/import-catalog.mjs "..\catalogs"
.\gradlew.bat :app:assembleOperativoRelease
```

El APK generado por el ensamblado `release` requiere la misma firma de distribución para actualizar instalaciones anteriores.

## Actualizaciones de Telecom

Telecom consulta la versión estable más reciente de GitHub Releases al abrirse. Si hay una versión superior con un archivo `Telecom-X.Y.Z.apk`, aparece el botón **Actualizar**. Android solicita la confirmación de instalación.

El repositorio público permite consultar las versiones y descargar la APK sin configurar credenciales. Telecom verifica su huella, paquete, versión y firma antes de abrir el instalador. Puedes realizar una consulta manual desde **Perfil → Actualizaciones → Buscar actualización**. El registro local está disponible sin conexión. [Documentación de GitHub sobre Releases](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)
