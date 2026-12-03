-- rol que usara la API: solo puede leer
CREATE ROLE lector_web NOLOGIN;
GRANT lector_web TO sensores_app;
GRANT USAGE ON SCHEMA public TO lector_web;
GRANT SELECT ON lecturas TO lector_web;

-- promedio de un campo agrupado por intervalos (para no mandar cientos de miles de filas)
CREATE FUNCTION historial(p_topic text, p_campo text, p_desde timestamptz, p_paso interval)
RETURNS TABLE (instante timestamptz, valor double precision)
LANGUAGE sql STABLE AS $$
  SELECT date_bin(p_paso, ts, TIMESTAMPTZ '2000-01-01'),
         avg((payload->>p_campo)::double precision)
  FROM lecturas
  WHERE topic = p_topic AND ts >= p_desde AND payload ? p_campo
  GROUP BY 1
  ORDER BY 1
$$;
GRANT EXECUTE ON FUNCTION historial TO lector_web;