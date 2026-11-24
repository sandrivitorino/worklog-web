-- A lista simples do maior dia permitido (50 registros de 2000 caracteres, com "- " e quebras de linha)
-- tem cerca de 100 mil caracteres e nao cabia em VARCHAR(10000). SET DATA TYPE funciona no Postgres e no H2.
ALTER TABLE daily_summary ALTER COLUMN text SET DATA TYPE VARCHAR(120000);
