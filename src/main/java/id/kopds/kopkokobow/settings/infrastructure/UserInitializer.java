package id.kopds.kopkokobow.settings.infrastructure;

import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class UserInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserInitializer(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        String defaultHash = passwordEncoder.encode("123456");
        userRepository.insertIfAbsent("bendahara", defaultHash, "I Dewa Putu Ariyoga", UserRole.BENDAHARA, "Bendahara Koperasi");
        userRepository.insertIfAbsent("kasir", defaultHash, "Staf Kasir & Loket", UserRole.KASIR, "Kasir Harian");
        userRepository.insertIfAbsent("ketua", defaultHash, "I Gede Suweca", UserRole.KETUA, "Ketua Pengurus");
        userRepository.insertIfAbsent("sekretaris", defaultHash, "Ni Gusti Ayu Patmawati", UserRole.SEKRETARIS, "Sekretaris");
        userRepository.insertIfAbsent("pengawas", defaultHash, "I Ketut Sumadiarta, SH", UserRole.PENGAWAS, "Ketua Badan Pengawas");
    }
}
