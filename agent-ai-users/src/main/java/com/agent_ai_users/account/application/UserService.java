package com.agent_ai_users.account.application;

import com.agent_ai_users.account.application.port.in.UserIngestPort;
import com.agent_ai_users.account.domain.entities.UserData;
import com.agent_ai_users.account.domain.repository.UserDataRepository;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.apache.coyote.BadRequestException;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class UserService implements UserIngestPort {

    private final UserDataRepository userDataRepository;

    @Override
    public Optional<UserData> findById(@NonNull Long userDataId) {
        return userDataRepository.findById(userDataId);
    }

    @Override
    public Optional<UserData> findByEmail(@NonNull String email) {
        return userDataRepository.findByEmail(email);
    }

    @Override
    public Optional<UserData> findByUsername(@NonNull String username) {
        return userDataRepository.findByUsername(username);
    }

    @Override
    public UserData save(@NonNull UserData user) {
        return userDataRepository.save(user);
    }

    @Override
    public UserData  update(@NonNull UserData user) throws BadRequestException {
        if (findByUsername(user.getUsername()).isPresent()) {
            throw new BadRequestException("error.userWithUsernameAlreadyExists");
        }
        UserData dbUserData = userDataRepository.findById(user.getUserDataId()).orElse(null);
        if (dbUserData == null) {
            throw new BadRequestException("error.userNotFound");
        }
        dbUserData.setUsername(user.getUsername());
        return userDataRepository.save(dbUserData);
    }

    public List<UserData> getAll() {
        return userDataRepository.findAll();
    }

    public UserData getById(Long id) {
        return userDataRepository.findById(id).orElseThrow(() -> new UsernameNotFoundException("User not found"));
    }

    public UserData create(UserData user) throws BadRequestException {
        if (user == null || user.getUsername().isEmpty() || user.getEmail().isEmpty()) {
            throw new BadRequestException();
        }
        user.setUserDataId(null);
        return userDataRepository.save(user);
    }

    public void delete(Long id) {
        userDataRepository.findById(id).ifPresent(u -> userDataRepository.delete(id));
    }
}
