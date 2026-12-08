-- V7: inventário completo (RF-10, RF-11, RF-16).
-- Roda como fleetflow_owner (Flyway).

-- Veículos e equipamentos entram no mesmo cadastro das máquinas: tipos novos, marca, ano, placa,
-- número de série, unidade de medida (horas ou km) e situação.
ALTER TABLE equipment DROP CONSTRAINT equipment_type_check;
ALTER TABLE equipment ADD CONSTRAINT equipment_type_check CHECK (type IN (
    'ESCAVADEIRA', 'TRATOR_ESTEIRA', 'CARREGADEIRA', 'MOTONIVELADORA', 'RETROESCAVADEIRA',
    'ROLO_COMPACTADOR', 'CAMINHAO', 'CAMINHAO_CACAMBA', 'VEICULO_LEVE', 'EQUIPAMENTO', 'OUTRO'));

ALTER TABLE equipment
    ADD COLUMN brand         text CHECK (brand IS NULL OR length(btrim(brand)) BETWEEN 1 AND 40),
    ADD COLUMN model_year    integer CHECK (model_year IS NULL OR model_year BETWEEN 1950 AND 2100),
    -- Placa sem hífen e em maiúsculas (formato antigo ABC1234 e Mercosul ABC1D23).
    ADD COLUMN plate         text CHECK (plate IS NULL OR plate ~ '^[A-Z0-9]{7}$'),
    ADD COLUMN serial_number text CHECK (serial_number IS NULL OR length(btrim(serial_number)) BETWEEN 1 AND 40),
    ADD COLUMN meter_unit    text NOT NULL DEFAULT 'HOURS' CHECK (meter_unit IN ('HOURS', 'KM')),
    ADD COLUMN status        text NOT NULL DEFAULT 'AVAILABLE'
        CHECK (status IN ('AVAILABLE', 'IN_OPERATION', 'IN_MAINTENANCE'));

-- A leitura vale para horas ou km, então o nome deixa de falar em "hour".
ALTER TABLE equipment RENAME COLUMN hour_meter TO meter_reading;

CREATE UNIQUE INDEX equipment_plate_per_account_key
    ON equipment (account_id, plate) WHERE plate IS NOT NULL;

-- RF-16: o contador nunca diminui. O serviço já confere; isto é a rede de segurança do banco.
CREATE FUNCTION equipment_meter_never_decreases() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.meter_reading < OLD.meter_reading THEN
        RAISE EXCEPTION 'A leitura do equipamento nao pode diminuir (% -> %)',
            OLD.meter_reading, NEW.meter_reading USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER equipment_meter_never_decreases
    BEFORE UPDATE OF meter_reading ON equipment
    FOR EACH ROW EXECUTE FUNCTION equipment_meter_never_decreases();

-- Obra: cliente e endereço (texto). "Concluída" continua sendo active = false.
ALTER TABLE site
    ADD COLUMN client  text CHECK (client IS NULL OR length(btrim(client)) BETWEEN 1 AND 80),
    ADD COLUMN address text CHECK (address IS NULL OR length(btrim(address)) BETWEEN 1 AND 160);
