<div align="center">

<img src="app/src/main/res/drawable-nodpi/telecom_icon.png" width="100" alt="Icono de Telecom">

# Telecom

**Evaluación de centros de datos y cuartos de telecomunicaciones del IMSS**

Aplicación Android para levantar una visita, registrar hallazgos y evidencias, y generar documentos desde el teléfono.

**42 preguntas · 8 secciones · Captura sin conexión**

[Descargar Telecom 1.1.2](https://github.com/Israel8002/telecom_apk/releases/tag/v1.1.2) · [Ver las pantallas](#telecom-en-android) · [Compilar la APK](#compilar-la-apk) · [Usar el catálogo operativo](#catálogo-operativo)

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
5. Recupera el folio en **Historial**. En **Ver respuestas**, selecciona una pregunta y toca **Guardar edición** para volver al resumen.
6. Genera los documentos desde **Exportar** o **Generar oficio de evaluación**. Los enlaces quedan junto al estado **Finalizada**. En **Archivos por unidad** puedes recuperar los documentos y las fotos, ordenados del más reciente al más antiguo.

Las ocho secciones cubren condiciones físicas, seguridad, control, infraestructura, equipos, telefonía, sistema eléctrico y respaldo, y observaciones.

## Archivos de trabajo

| Formato | Qué incluye |
| --- | --- |
| **Excel maestro** | Perfil, evaluaciones, respuestas, evidencias y hallazgos. Al vincular la misma carpeta, Telecom recupera el registro. |
| **PDF** | Evaluación de una página carta con las preguntas aplicables. El reporte fotográfico comienza en la página dos y presenta hasta cuatro fotos por página. El historial también genera un informe consolidado. |
| **Oficio PDF** | Oficio con los requerimientos de la evaluación, dirigido a dos o tres funcionarios. Selecciona los cargos correspondientes e ingresa sus nombres antes de generar. |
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

Cuando el repositorio sea privado, abre **Perfil → Actualizaciones → Configurar acceso a GitHub**. Usa un token de acceso detallado limitado a `Israel8002/telecom_apk` con el permiso **Contents** de solo lectura. Telecom guarda el token cifrado en el teléfono y verifica que la APK descargada tenga el paquete y la firma de la instalación actual. Las consultas sin red mantienen disponible el trabajo local. [Documentación de GitHub sobre permisos para Releases](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)
