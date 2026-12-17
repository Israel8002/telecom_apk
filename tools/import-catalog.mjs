import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const [source, edition = 'operativo'] = process.argv.slice(2);
if (!source || !['operativo', 'demo'].includes(edition)) {
    throw new Error('Uso: node tools/import-catalog.mjs <carpeta-catalogs> [operativo|demo]');
}

const siteKeys = ['cities', 'units', 'rooms'];
const keys = ['sections', 'questions', 'pdf-layout', ...(edition === 'operativo' ? siteKeys : [])];
const catalog = Object.fromEntries(await Promise.all(keys.map(async key => {
    const code = await readFile(resolve(source, key + '.js'), 'utf8');
    const module = await import('data:text/javascript;base64,' + Buffer.from(code).toString('base64'));
    return [key === 'pdf-layout' ? 'pdfLayout' : key, Object.values(module)[0]];
})));

if (edition === 'demo') {
    catalog.cities = [
        { id: 'MXL', nombre: 'Mexicali' }, { id: 'TIJ', nombre: 'Tijuana' },
        { id: 'ENS', nombre: 'Ensenada' }, { id: 'TKT', nombre: 'Tecate' }
    ];
    catalog.units = catalog.cities.flatMap((city, index) => [
        { id: index * 2 + 1, cityId: city.id, nombre: 'Centro de Datos Demo', tipo: 'Unidad de prueba', activo: true },
        { id: index * 2 + 2, cityId: city.id, nombre: 'Unidad de Capacitación', tipo: 'Unidad de prueba', activo: true }
    ]);
    catalog.rooms = catalog.units.flatMap(unit => [
        { id: unit.id + '-MDF', unitId: unit.id, nombre: 'MDF · Sala principal' },
        { id: unit.id + '-IDF', unitId: unit.id, nombre: 'IDF · Sala secundaria' }
    ]);
    catalog.pdfLayout.legalTitle = 'Datos de demostración';
    catalog.pdfLayout.legalText = 'Este documento se generó con una unidad ficticia para mostrar el flujo de evaluación.';
    catalog.pdfLayout.legalRef = '';
}

const target = new URL('../app/src/' + edition + '/assets/catalog.json', import.meta.url);
await mkdir(dirname(fileURLToPath(target)), { recursive: true });
await writeFile(target, JSON.stringify(catalog, null, 2) + '\n');
console.log(edition + ': ' + catalog.units.filter(unit => unit.activo).length +
    ' unidades activas, ' + catalog.rooms.length + ' cuartos, ' + catalog.questions.length + ' preguntas');
