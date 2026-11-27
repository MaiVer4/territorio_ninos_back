-- V15__tienda_online_alquileres_e_imagenes.sql
-- Agrega imagen_url en atracciones, campos públicos/promo en configuracion_parque,
-- catálogo de paquetes de alquiler para fiestas (12 con precio + 6 bajo cotización)
-- y tablas de reservas de alquiler online.

DO $$
BEGIN
    IF to_regclass('public.atracciones') IS NOT NULL THEN
        ALTER TABLE atracciones ADD COLUMN IF NOT EXISTS imagen_url VARCHAR(500);
    END IF;

    IF to_regclass('public.configuracion_parque') IS NOT NULL THEN
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS eslogan VARCHAR(255) DEFAULT 'Inflamos tu Diversión';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS horario_atencion VARCHAR(255) DEFAULT 'Lunes a Domingo · 2:00 PM a 9:00 PM';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS instagram_handle VARCHAR(120) DEFAULT '@_territorio.de.ninos_';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS facebook_handle VARCHAR(120) DEFAULT 'territorio.de.ninos_';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS google_maps_url VARCHAR(500) DEFAULT 'https://maps.google.com/?q=Estadio+Centenario+Armenia+Quindio';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS promo_miercoles_activa BOOLEAN NOT NULL DEFAULT TRUE;
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS promo_miercoles_titulo VARCHAR(255) DEFAULT '¡Miércoles 2x1 en todas nuestras atracciones!';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS promo_miercoles_detalle VARCHAR(600) DEFAULT 'Los miércoles te diviertes el doble en atracciones disponibles y disfrutas súper descuentos en todo nuestro Mall de Comidas. Aplica únicamente para consumo en punto físico. Sujeto a condiciones climáticas.';
        ALTER TABLE configuracion_parque ADD COLUMN IF NOT EXISTS porcentaje_anticipo_alquiler INTEGER NOT NULL DEFAULT 50;

        UPDATE configuracion_parque
        SET direccion = 'Frente al Estadio Centenario'
        WHERE direccion = 'Av. Bolívar # 14N-55';

        UPDATE configuracion_parque
        SET telefono = '+57 318 822 3667'
        WHERE telefono = '+57 310 456 7890';
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS paquetes_alquiler (
    id BIGSERIAL PRIMARY KEY,
    codigo VARCHAR(60) NOT NULL UNIQUE,
    nombre VARCHAR(120) NOT NULL,
    categoria VARCHAR(60) NOT NULL,
    descripcion VARCHAR(500),
    imagen_url VARCHAR(500),
    precio NUMERIC(12,2),
    bajo_cotizacion BOOLEAN NOT NULL DEFAULT FALSE,
    horas_incluidas INTEGER NOT NULL DEFAULT 4,
    operarios_incluidos INTEGER NOT NULL DEFAULT 1,
    incluye_transporte_armenia BOOLEAN NOT NULL DEFAULT TRUE,
    destacado BOOLEAN NOT NULL DEFAULT FALSE,
    etiqueta_especial VARCHAR(80),
    orden_visual INTEGER NOT NULL DEFAULT 0,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW()
);

INSERT INTO paquetes_alquiler (
    codigo, nombre, categoria, descripcion, imagen_url, precio, bajo_cotizacion,
    horas_incluidas, operarios_incluidos, incluye_transporte_armenia, destacado, etiqueta_especial, orden_visual, activo
) VALUES
    ('cama-elastica', 'Cama Elástica', 'CAMA_ELASTICA', 'Trampolín circular con malla perimetral de seguridad para fiestas infantiles.', '/images/cama-elastica.webp', 180000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 1, TRUE),
    ('castillo-mickey-mago', 'Castillo Mickey Mago', 'INFLABLE_PEQUENO', 'Inflable pequeño con tobogán frontal ideal para espacios compactos y niños pequeños.', '/images/castillo-mickey-mago.webp', 200000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 2, TRUE),
    ('inflable-mario-bros', 'Inflable Mario Bros', 'INFLABLE_MEDIANO', 'Castillo inflable mediano temático de Mario Bros lleno de color y aventura.', '/images/inflable-mario-bros.webp', 400000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 3, TRUE),
    ('inflable-mico', 'Inflable Mico', 'INFLABLE_MEDIANO', 'Inflable mediano de selva con gorila gigante, palmeras y amplia zona de salto.', '/images/inflable-mico.webp', 400000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 4, TRUE),
    ('inflable-looney-tunes', 'Inflable Looney Tunes', 'INFLABLE_GRANDE', 'Castillo inflable grande con doble torre y personajes clásicos.', '/images/inflable-looney-tunes.webp', 480000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 5, TRUE),
    ('inflable-rey-leon', 'Inflable Rey León', 'INFLABLE_GRANDE', 'Castillo inflable grande de sabana y aventura con amplia capacidad.', '/images/inflable-rey-leon.webp', 480000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 6, TRUE),
    ('inflable-ponny', 'Inflable Ponny', 'INFLABLE_GRANDE', 'Inflable grande con doble tobogán y figuras de ponis para saltar sin parar.', '/images/inflable-ponny.webp', 480000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 7, TRUE),
    ('toro-mecanico', 'Toro Mecánico', 'MECANICO_RETO', 'Toro mecánico profesional con arena inflable temática rodeo para todas las edades.', '/images/toro-mecanico.webp', 650000.00, FALSE, 4, 1, TRUE, TRUE, 'Más popular', 8, TRUE),
    ('escalador', 'Escalador Superclimb', 'MECANICO_RETO', 'Muro inflable de escalada con líneas de seguridad y arnés.', '/images/escalador.webp', 650000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 9, TRUE),
    ('palo-loco', 'Palo Loco', 'MECANICO_RETO', 'Arena inflable de destreza con brazo giratorio acolchado.', '/images/palo-loco.webp', 650000.00, FALSE, 4, 1, TRUE, FALSE, NULL, 10, TRUE),
    ('inflable-gigante-acuatico', 'Inflable Gigante Acuático', 'INFLABLE_GIGANTE', 'Megatobogán inflable con pista larga y palmeras, ideal para fiestas acuáticas.', '/images/inflable-gigante-acuatico.webp', 700000.00, FALSE, 4, 1, TRUE, TRUE, 'Para fiestas acuáticas', 11, TRUE),
    ('piscina-pelotas', 'Piscina de Pelotas Modular', 'MODULAR', 'Estructura modular gigante de dos niveles con malla protectora y tobogán tubular.', '/images/piscina-pelotas.webp', 750000.00, FALSE, 4, 1, TRUE, TRUE, 'Estructura gigante', 12, TRUE),
    ('jumping', 'Jumping (Bungee Trampolín)', 'ATRACCION_ESPECIAL', 'Salto acrobático asistido con arnés y elásticos supervisado por operario.', '/images/jumping.webp', NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 13, TRUE),
    ('rueda-chicago', 'Rueda de Chicago', 'ATRACCION_ESPECIAL', 'Rueda panorámica infantil con cabinas protegidas para eventos especiales.', '/images/rueda-chicago.webp', NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 14, TRUE),
    ('carrusel', 'Carrusel Infantil', 'ATRACCION_ESPECIAL', 'Carrusel clásico infantil para ferias, colegios y celebraciones grandes.', NULL, NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 15, TRUE),
    ('botes-acuaticos', 'Botes Acuáticos', 'ATRACCION_ESPECIAL', 'Piscina portátil con botes infantiles para fiestas al aire libre.', NULL, NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 16, TRUE),
    ('arenero', 'Arenero Infantil', 'ATRACCION_ESPECIAL', 'Zona sensorial segura para los más pequeños en celebraciones familiares.', NULL, NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 17, TRUE),
    ('simulador-3d', 'Simulador 3D', 'ATRACCION_ESPECIAL', 'Experiencia inmersiva 3D ideal para fiestas juveniles y eventos empresariales.', NULL, NULL, TRUE, 4, 1, TRUE, FALSE, 'Bajo cotización', 18, TRUE)
ON CONFLICT (codigo) DO NOTHING;

CREATE TABLE IF NOT EXISTS reservas_alquiler (
    id BIGSERIAL PRIMARY KEY,
    codigo_reserva VARCHAR(40) NOT NULL UNIQUE,
    nombre_cliente VARCHAR(150) NOT NULL,
    documento_cliente VARCHAR(30) NOT NULL,
    telefono_cliente VARCHAR(30) NOT NULL,
    correo_cliente VARCHAR(150) NOT NULL,
    fecha_evento DATE NOT NULL,
    hora_inicio VARCHAR(20) NOT NULL,
    horas_adicionales INTEGER NOT NULL DEFAULT 0,
    municipio VARCHAR(80) NOT NULL,
    direccion_evento VARCHAR(255) NOT NULL,
    observaciones VARCHAR(1000),
    modalidad_pago VARCHAR(20) NOT NULL,
    metodo_pago VARCHAR(30),
    codigo_referencia_pago VARCHAR(100),
    porcentaje_anticipo INTEGER NOT NULL DEFAULT 50,
    total_estimado NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    monto_pagado NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    saldo_pendiente NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    requiere_cotizacion_transporte BOOLEAN NOT NULL DEFAULT FALSE,
    requiere_cotizacion_items BOOLEAN NOT NULL DEFAULT FALSE,
    estado VARCHAR(25) NOT NULL DEFAULT 'PENDIENTE',
    notas_admin VARCHAR(1000),
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW(),
    fecha_actualizacion TIMESTAMP
);

CREATE TABLE IF NOT EXISTS reserva_alquiler_items (
    id BIGSERIAL PRIMARY KEY,
    reserva_id BIGINT NOT NULL REFERENCES reservas_alquiler(id),
    paquete_id BIGINT REFERENCES paquetes_alquiler(id),
    nombre_paquete VARCHAR(120) NOT NULL,
    cantidad INTEGER NOT NULL,
    precio_unitario NUMERIC(12,2),
    subtotal NUMERIC(12,2) NOT NULL DEFAULT 0.00,
    bajo_cotizacion BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE INDEX IF NOT EXISTS idx_reserva_alquiler_estado_fecha
    ON reservas_alquiler (estado, fecha_evento);
CREATE INDEX IF NOT EXISTS idx_reserva_alquiler_codigo
    ON reservas_alquiler (codigo_reserva);
CREATE INDEX IF NOT EXISTS idx_reserva_alquiler_doc
    ON reservas_alquiler (documento_cliente);
