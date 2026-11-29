-- V16__imagenes_paquetes_alquiler_faltantes.sql
-- Asigna las 4 imágenes generadas (.webp) a los paquetes bajo cotización
-- sin alterar el checksum de V15.

DO $$
BEGIN
    IF to_regclass('public.paquetes_alquiler') IS NOT NULL THEN
        UPDATE paquetes_alquiler
        SET imagen_url = '/images/carrusel.webp'
        WHERE codigo = 'carrusel' AND (imagen_url IS NULL OR imagen_url = '');

        UPDATE paquetes_alquiler
        SET imagen_url = '/images/botes-acuaticos.webp'
        WHERE codigo = 'botes-acuaticos' AND (imagen_url IS NULL OR imagen_url = '');

        UPDATE paquetes_alquiler
        SET imagen_url = '/images/arenero.webp'
        WHERE codigo = 'arenero' AND (imagen_url IS NULL OR imagen_url = '');

        UPDATE paquetes_alquiler
        SET imagen_url = '/images/simulador-3d.webp'
        WHERE codigo = 'simulador-3d' AND (imagen_url IS NULL OR imagen_url = '');
    END IF;
END $$;
