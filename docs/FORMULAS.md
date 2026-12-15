# Fórmulas

Implementadas en `importer/excel/Formulas.kt`, con pruebas en `TablaImporterTest`.
Si falta un dato de entrada, el resultado es «sin dato»: no se estima en silencio.

| Indicador | Fórmula | Tipo |
|---|---|---|
| Velocidad media | distancia (km) / tiempo en movimiento (h) | Calculado |
| Ritmo | tiempo en movimiento (s) / distancia (km) | Calculado |
| IMC | peso (kg) / altura (m)² | Calculado |
| FC máxima (si no hay dato en el perfil) | 208 − 0,7 × edad (Tanaka) | Estimado |
| Zonas de FC | 50–60–70–80–90–100 % de la FC máxima | Calculado |

## Recorridos (`importer/track/TrackStats.kt`)

| Indicador | Fórmula | Tipo |
|---|---|---|
| Distancia entre puntos GPS | Haversine, radio terrestre 6 371 km (si el dispositivo no da la distancia) | Calculado |
| Tiempo en movimiento | Suma de intervalos ≤ 30 s con velocidad > 0,5 m/s | Calculado |
| Desnivel + / − | Suma de cambios de altitud con histéresis de 3 m (filtra el ruido) | Calculado |
| Pendiente | Diferencia de altitud / distancia, en tramos de ≥ 100 m (análisis) o ±50 m (mapa) | Calculado |
| Índice de dificultad (0–10) | 10 × (0,4·min(desnivel/km ÷ 40, 1) + 0,3·min(km ÷ 100, 1) + 0,3·min(pend. máx ÷ 15 %, 1)) | Calculado |
| Subida exigente | Tramo ascendente ≥ 500 m con pendiente media > 4 %; termina al bajar más de 15 m | Calculado |

Si el archivo FIT trae el resumen del dispositivo (mensaje *session*), esos valores se guardan como
**medidos** y tienen prioridad sobre los calculados.

Las calorías del Excel y de los dispositivos Garmin se guardan como **medidas** (las calcula el
dispositivo). Cuando la app tenga que estimarlas se marcarán **E**.

## Salud y mejoría (`ui/screens/HealthScreen.kt`, 2.0.0)

| Indicador | Fórmula | Tipo |
|---|---|---|
| Tendencia | Media de los últimos 7 días con dato (peso: últimos 7 registros) | Calculado |
| Eficiencia aeróbica | Velocidad media (m/min) ÷ FC media (ppm) = metros por latido | Calculado |
| FC mínima diaria | Mínimo de la FC del día en Health Connect (solo si el reloj no da la FC en reposo) | Calculado |
| Tabla de mejoría | Media mensual; verde si el mes actual mejora (FC en reposo y ritmo: más bajo es mejor) | Calculado |

Referencia mostrada para la FC en reposo: 60–100 ppm en adultos; más baja en personas entrenadas.
