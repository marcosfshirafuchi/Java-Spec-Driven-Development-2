package br.com.ecommerce.config;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Garante compatibilidade de bancos H2 locais já existentes com a evolução dos enums de pedido/pagamento
 * e com o modelo single-tenant (já que Hibernate ddl-auto: update não altera colunas ENUM nem remove colunas antigas).
 */
@Configuration
public class SchemaCompatibilityConfig {

    @Bean
    SmartInitializingSingleton h2SchemaCompatibilityInitializer(DataSource dataSource) {
        return () -> migrateLegacyH2Columns(dataSource);
    }

    private void migrateLegacyH2Columns(DataSource dataSource) {
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (!"H2".equalsIgnoreCase(product)) {
                return;
            }
            try (Statement st = conn.createStatement()) {
                upgradeEnumColumnToVarchar(conn, st, "ORDERS", "STATUS");
                upgradeEnumColumnToVarchar(conn, st, "PAYMENTS", "STATUS");
                for (String table : List.of("USERS", "PRODUCTS", "ORDERS")) {
                    if (columnExists(conn, table, "TENANT_ID")) {
                        st.execute("ALTER TABLE " + table + " DROP COLUMN IF EXISTS TENANT_ID");
                    }
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Falha ao compatibilizar schema H2 local", e);
        }
    }

    private void upgradeEnumColumnToVarchar(Connection conn, Statement st, String table, String column) throws SQLException {
        String sql = "SELECT DATA_TYPE FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && "ENUM".equalsIgnoreCase(rs.getString(1))) {
                    st.execute("ALTER TABLE " + table + " ALTER COLUMN " + column + " VARCHAR(32)");
                }
            }
        }
    }

    private boolean columnExists(Connection conn, String table, String column) throws SQLException {
        String sql = "SELECT 1 FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = ? AND COLUMN_NAME = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
