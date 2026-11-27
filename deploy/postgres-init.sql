\getenv tinyclass_password TINYCLASS_DB_PASSWORD
CREATE ROLE tinyclass LOGIN PASSWORD :'tinyclass_password';
ALTER DATABASE tinyclass OWNER TO tinyclass;
