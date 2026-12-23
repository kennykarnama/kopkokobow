package id.kopds.kopkokobow.accounting.domain;

import java.util.List;
import java.util.Optional;

public interface AccountRepository {
    List<Account> findAll();
    Optional<Account> findByCode(String code);
}
