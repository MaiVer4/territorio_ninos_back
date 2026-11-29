-- V0__esquema_base.sql
-- Esquema base idempotente para inicializar bases de datos limpias con Flyway antes de V1..V14.
-- En bases de datos existentes creadas previamente con Hibernate, baseline-version=0 omite V0
-- y aplica directamente V1..V14.

CREATE TABLE IF NOT EXISTS roles (
    id BIGSERIAL PRIMARY KEY,
    nombre VARCHAR(50) NOT NULL UNIQUE,
    descripcion VARCHAR(255),
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS usuarios (
    id BIGSERIAL PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL,
    correo VARCHAR(150) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW(),
    fecha_actualizacion TIMESTAMP,
    rol_id BIGINT NOT NULL REFERENCES roles(id)
);

CREATE TABLE IF NOT EXISTS atracciones (
    id BIGSERIAL PRIMARY KEY,
    nombre VARCHAR(255) NOT NULL UNIQUE,
    descripcion VARCHAR(255),
    tarifa_minuto NUMERIC(10,2) NOT NULL,
    estado VARCHAR(255) NOT NULL,
    tipo VARCHAR(255) NOT NULL DEFAULT 'TEMPORIZADA',
    capacidad_maxima INTEGER NOT NULL DEFAULT 1,
    duracion_minutos_base INTEGER NOT NULL DEFAULT 15,
    tolerancia_minutos INTEGER NOT NULL DEFAULT 0,
    caidas_limite INTEGER NOT NULL DEFAULT 3,
    edad_minima INTEGER,
    edad_maxima INTEGER,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS clientes (
    id BIGSERIAL PRIMARY KEY,
    numero_documento VARCHAR(20) NOT NULL UNIQUE,
    nombres VARCHAR(100) NOT NULL,
    apellidos VARCHAR(100) NOT NULL,
    telefono VARCHAR(20),
    correo VARCHAR(100),
    fecha_registro TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS menores (
    id BIGSERIAL PRIMARY KEY,
    cliente_id BIGINT NOT NULL REFERENCES clientes(id),
    numero_documento VARCHAR(20),
    nombre_completo VARCHAR(150) NOT NULL,
    fecha_nacimiento DATE,
    edad INTEGER,
    fecha_registro TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_menor_documento ON menores (numero_documento);
CREATE INDEX IF NOT EXISTS idx_menor_cliente ON menores (cliente_id);

CREATE TABLE IF NOT EXISTS tarifas_tiempo (
    id BIGSERIAL PRIMARY KEY,
    atraccion_id BIGINT NOT NULL REFERENCES atracciones(id),
    duracion_minutos INTEGER NOT NULL,
    precio NUMERIC(10,2) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_atraccion_duracion UNIQUE (atraccion_id, duracion_minutos)
);

CREATE TABLE IF NOT EXISTS tarifas_evento (
    id BIGSERIAL PRIMARY KEY,
    atraccion_id BIGINT NOT NULL REFERENCES atracciones(id),
    intentos INTEGER NOT NULL,
    precio NUMERIC(10,2) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    fecha_creacion TIMESTAMP NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_atraccion_intentos UNIQUE (atraccion_id, intentos)
);

CREATE TABLE IF NOT EXISTS asignaciones_operario (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL REFERENCES usuarios(id),
    atraccion_id BIGINT NOT NULL REFERENCES atracciones(id),
    fecha_asignacion DATE NOT NULL,
    hora_inicio TIMESTAMP NOT NULL,
    hora_fin TIMESTAMP,
    estado VARCHAR(20) NOT NULL DEFAULT 'ACTIVA',
    observaciones VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS turnos_caja (
    id BIGSERIAL PRIMARY KEY,
    usuario_id BIGINT NOT NULL,
    monto_base NUMERIC(12,2) NOT NULL,
    fecha_apertura TIMESTAMP NOT NULL,
    fecha_cierre TIMESTAMP,
    ventas_efectivo_sistema NUMERIC(12,2),
    monto_efectivo_reportado NUMERIC(12,2),
    diferencia NUMERIC(12,2),
    estado VARCHAR(20) NOT NULL,
    observaciones TEXT,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_turno_usuario_estado ON turnos_caja (usuario_id, estado, fecha_apertura DESC);

CREATE TABLE IF NOT EXISTS configuracion_parque (
    id BIGSERIAL PRIMARY KEY,
    nombre_parque VARCHAR(255) NOT NULL,
    nombre_comercial VARCHAR(255),
    razon_social VARCHAR(255),
    nit VARCHAR(255) NOT NULL,
    direccion VARCHAR(255),
    telefono VARCHAR(255),
    ciudad VARCHAR(255),
    politicas_seguridad VARCHAR(2000),
    ancho_papel_mm INTEGER DEFAULT 80,
    mensaje_pie VARCHAR(255),
    pie_ticket_legal VARCHAR(2000),
    tiempo_gracia_general_segundos INTEGER NOT NULL DEFAULT 60,
    aplica_impuesto BOOLEAN NOT NULL DEFAULT TRUE,
    porcentaje_impuesto NUMERIC(5,2) NOT NULL DEFAULT 0.00
);

CREATE TABLE IF NOT EXISTS password_reset_token (
    id BIGSERIAL PRIMARY KEY,
    token VARCHAR(64) NOT NULL UNIQUE,
    usuario_id BIGINT NOT NULL UNIQUE REFERENCES usuarios(id),
    fecha_expiracion TIMESTAMP NOT NULL
);
