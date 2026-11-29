-- V17__seed_atracciones_parque_e_imagenes.sql
-- Inserta de forma idempotente las 18 atracciones oficiales del parque con su imagen_url (.webp),
-- actualiza imagen_url en atracciones existentes que aún no tengan imagen asignada
-- y crea tarifas base activas editables para que aparezcan listas en Taquilla, Admin y Tienda Online.

DO $$
DECLARE
    rec RECORD;
    v_atraccion_id BIGINT;
BEGIN
    IF to_regclass('public.atracciones') IS NOT NULL THEN
        FOR rec IN
            SELECT * FROM (VALUES
                ('PISCINA DE PELOTAS', 'Zona modular gigante de dos niveles con piscina de pelotas y tobogán tubular', 1000.00, 'TEMPORIZADA', 20, 20, 1, 3, 1, 10, '/images/piscina-pelotas.webp'),
                ('TORO MECÁNICO', 'Toro mecánico profesional con arena inflable temática rodeo', 5000.00, 'EVENTOS_CAIDAS', 1, 10, 0, 3, 5, 17, '/images/toro-mecanico.webp'),
                ('ESCALADOR SUPERCLIMB', 'Muro inflable de escalada con líneas de seguridad y arnés', 4000.00, 'EVENTOS_CAIDAS', 2, 10, 0, 2, 4, 15, '/images/escalador.webp'),
                ('PALO LOCO', 'Arena inflable de destreza con brazo giratorio acolchado', 3500.00, 'EVENTOS_CAIDAS', 6, 10, 0, 3, 5, 16, '/images/palo-loco.webp'),
                ('JUMPING', 'Bungee trampolín con arnés de seguridad asistido por operario', 1500.00, 'TEMPORIZADA', 4, 10, 1, 3, 3, 14, '/images/jumping.webp'),
                ('RUEDA DE CHICAGO', 'Rueda panorámica infantil al aire libre con cabinas protegidas', 1000.00, 'TEMPORIZADA', 12, 10, 1, 3, 2, 12, '/images/rueda-chicago.webp'),
                ('CARRUSEL INFANTIL', 'Carrusel clásico infantil con figuras y carritos coloridos', 1000.00, 'TEMPORIZADA', 12, 10, 1, 3, 1, 10, '/images/carrusel.webp'),
                ('BOTES ACUÁTICOS', 'Piscina con botes acuáticos infantiles al aire libre', 1000.00, 'TEMPORIZADA', 6, 15, 1, 3, 3, 12, '/images/botes-acuaticos.webp'),
                ('ARENERO INFANTIL', 'Zona sensorial segura con arena limpia y juguetes bajo carpa', 800.00, 'TEMPORIZADA', 15, 20, 1, 3, 1, 7, '/images/arenero.webp'),
                ('SIMULADOR 3D', 'Cabina de experiencia inmersiva 3D para niños y jóvenes', 1500.00, 'TEMPORIZADA', 4, 10, 0, 3, 5, 17, '/images/simulador-3d.webp'),
                ('CAMA ELÁSTICA', 'Trampolín con malla perimetral de seguridad al aire libre', 900.00, 'TEMPORIZADA', 8, 15, 1, 3, 2, 12, '/images/cama-elastica.webp'),
                ('INFLABLE GIGANTE ACUÁTICO', 'Megatobogán inflable con pista larga y palmeras', 1000.00, 'TEMPORIZADA', 15, 15, 1, 3, 4, 14, '/images/inflable-gigante-acuatico.webp'),
                ('INFLABLE MARIO BROS', 'Castillo inflable mediano temático de aventura', 1000.00, 'TEMPORIZADA', 12, 15, 1, 3, 3, 12, '/images/inflable-mario-bros.webp'),
                ('INFLABLE MICO', 'Inflable circular de selva con gorila gigante y palmeras', 1000.00, 'TEMPORIZADA', 10, 15, 1, 3, 3, 12, '/images/inflable-mico.webp'),
                ('INFLABLE LOONEY TUNES', 'Castillo inflable grande de doble torre y tobogán', 1000.00, 'TEMPORIZADA', 14, 15, 1, 3, 3, 12, '/images/inflable-looney-tunes.webp'),
                ('INFLABLE REY LEÓN', 'Castillo inflable grande temático de sabana y aventura', 1000.00, 'TEMPORIZADA', 14, 15, 1, 3, 3, 12, '/images/inflable-rey-leon.webp'),
                ('INFLABLE PONNY', 'Inflable grande con doble tobogán y figuras coloridas', 1000.00, 'TEMPORIZADA', 12, 15, 1, 3, 3, 12, '/images/inflable-ponny.webp'),
                ('CASTILLO MICKEY MAGO', 'Castillo inflable pequeño con tobogán frontal para los más chicos', 900.00, 'TEMPORIZADA', 8, 15, 1, 3, 1, 6, '/images/castillo-mickey-mago.webp')
            ) AS t(nombre, descripcion, tarifa_minuto, tipo, capacidad_maxima, duracion_minutos_base, tolerancia_minutos, caidas_limite, edad_minima, edad_maxima, imagen_url)
        LOOP
            SELECT id INTO v_atraccion_id
            FROM atracciones
            WHERE UPPER(nombre) = UPPER(rec.nombre)
            LIMIT 1;

            IF v_atraccion_id IS NULL THEN
                INSERT INTO atracciones (
                    nombre, descripcion, tarifa_minuto, estado, tipo,
                    capacidad_maxima, duracion_minutos_base, tolerancia_minutos, caidas_limite,
                    edad_minima, edad_maxima, imagen_url, fecha_creacion
                ) VALUES (
                    rec.nombre, rec.descripcion, rec.tarifa_minuto, 'ACTIVO', rec.tipo,
                    rec.capacidad_maxima, rec.duracion_minutos_base, rec.tolerancia_minutos, rec.caidas_limite,
                    rec.edad_minima, rec.edad_maxima, rec.imagen_url, NOW()
                )
                RETURNING id INTO v_atraccion_id;
            ELSE
                UPDATE atracciones
                SET imagen_url = rec.imagen_url
                WHERE id = v_atraccion_id
                  AND (imagen_url IS NULL OR TRIM(imagen_url) = '');
            END IF;

            IF rec.tipo = 'TEMPORIZADA' AND to_regclass('public.tarifas_tiempo') IS NOT NULL THEN
                INSERT INTO tarifas_tiempo (atraccion_id, duracion_minutos, precio, activo, fecha_creacion)
                VALUES
                    (v_atraccion_id, rec.duracion_minutos_base, ROUND(rec.tarifa_minuto * rec.duracion_minutos_base, 2), TRUE, NOW()),
                    (v_atraccion_id, rec.duracion_minutos_base * 2, ROUND(rec.tarifa_minuto * rec.duracion_minutos_base * 1.8, 2), TRUE, NOW())
                ON CONFLICT (atraccion_id, duracion_minutos) DO NOTHING;
            ELSIF rec.tipo = 'EVENTOS_CAIDAS' AND to_regclass('public.tarifas_evento') IS NOT NULL THEN
                INSERT INTO tarifas_evento (atraccion_id, intentos, precio, activo, fecha_creacion)
                VALUES
                    (v_atraccion_id, rec.caidas_limite, ROUND(rec.tarifa_minuto * 2, 2), TRUE, NOW()),
                    (v_atraccion_id, rec.caidas_limite + 2, ROUND(rec.tarifa_minuto * 3, 2), TRUE, NOW())
                ON CONFLICT (atraccion_id, intentos) DO NOTHING;
            END IF;
        END LOOP;
    END IF;
END $$;
