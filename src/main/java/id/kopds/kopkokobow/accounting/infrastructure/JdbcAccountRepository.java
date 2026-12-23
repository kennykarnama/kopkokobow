package id.kopds.kopkokobow.accounting.infrastructure;

import id.kopds.kopkokobow.accounting.domain.Account;
import id.kopds.kopkokobow.accounting.domain.AccountRepository;
import id.kopds.kopkokobow.accounting.domain.AccountType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class JdbcAccountRepository implements AccountRepository {

    private final JdbcClient jdbc;

    public JdbcAccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Account> findAll() {
        return jdbc.sql("""
                SELECT code, name, type, normal_side, excel_column, sort_order, is_active
                FROM accounts
                ORDER BY sort_order ASC, code ASC
                """)
                .query((rs, rowNum) -> new Account(
                        rs.getString("code"),
                        rs.getString("name"),
                        AccountType.valueOf(rs.getString("type")),
                        rs.getString("normal_side"),
                        rs.getString("excel_column"),
                        rs.getInt("sort_order"),
                        rs.getInt("is_active") == 1
                ))
                .list();
    }

    @Override
    public Optional<Account> findByCode(String code) {
        return jdbc.sql("""
                SELECT code, name, type, normal_side, excel_column, sort_order, is_active
                FROM accounts
                WHERE code = :code
                """)
                .param("code", code)
                .query((rs, rowNum) -> new Account(
                        rs.getString("code"),
                        rs.getString("name"),
                        AccountType.valueOf(rs.getString("type")),
                        rs.getString("normal_side"),
                        rs.getString("excel_column"),
                        rs.getInt("sort_order"),
                        rs.getInt("is_active") == 1
                ))
                .optional();
    }
}
