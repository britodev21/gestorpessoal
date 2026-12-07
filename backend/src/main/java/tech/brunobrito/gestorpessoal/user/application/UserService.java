package tech.brunobrito.gestorpessoal.user.application;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tech.brunobrito.gestorpessoal.user.domain.User;
import tech.brunobrito.gestorpessoal.user.infrastructure.UserRepository;

/** Interface pública do módulo de usuários. E-mails chegam já normalizados (RN-63). */
@Service
public class UserService {

    private final UserRepository repository;
    private final Clock clock;

    public UserService(UserRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Transactional
    public UserView createUser(String name, String normalizedEmail, String passwordHash) {
        if (repository.existsByEmail(normalizedEmail)) {
            throw new EmailAlreadyUsedException();
        }
        try {
            return toView(repository.saveAndFlush(User.create(name, normalizedEmail, passwordHash)));
        } catch (DataIntegrityViolationException ex) {
            // cadastro simultâneo com o mesmo e-mail: a unicidade do banco decide
            throw new EmailAlreadyUsedException();
        }
    }

    @Transactional(readOnly = true)
    public Optional<UserCredentials> findCredentialsByEmail(String normalizedEmail) {
        return repository.findByEmail(normalizedEmail)
                .map(user -> new UserCredentials(user.getId(), user.getName(), user.getEmail(), user.getPasswordHash(),
                        user.isActive()));
    }

    @Transactional(readOnly = true)
    public UserView getUser(UUID id) {
        return repository.findById(id).map(UserService::toView)
                .orElseThrow(() -> new IllegalStateException("Usuário inexistente: " + id));
    }

    /** Usuário ativo com este id; vazio se não existir ou estiver bloqueado. */
    @Transactional(readOnly = true)
    public Optional<UserView> findActiveUser(UUID id) {
        return repository.findById(id).filter(User::isActive).map(UserService::toView);
    }

    @Transactional
    public void updatePasswordHash(UUID userId, String passwordHash) {
        repository.findById(userId).orElseThrow(() -> new IllegalStateException("Usuário inexistente: " + userId))
                .changePasswordHash(passwordHash);
    }

    @Transactional
    public void recordLogin(UUID userId) {
        repository.findById(userId).ifPresent(user -> user.recordLogin(clock.instant()));
    }

    private static UserView toView(User user) {
        return new UserView(user.getId(), user.getName(), user.getEmail());
    }
}
