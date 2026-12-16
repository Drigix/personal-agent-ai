package com.agent_ai_users.web.controllers;

import com.agent_ai_users.account.application.UserService;
import com.agent_ai_users.account.domain.entities.UserData;
import org.apache.coyote.BadRequestException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/userService")
@SessionAttributes("userService")
public class UserController {

    private final UserService userService;

    UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/getAllUsers")
    public ResponseEntity<List<UserData>> getAllUsers() {
        List<UserData> userDataList = userService.getAll();
        return ResponseEntity.ok(userDataList);
    }

    @GetMapping("/getById")
    public ResponseEntity<UserData> getUserById(@RequestParam Long userDataId) {
        UserData userData = userService.findById(userDataId).orElse(null);
        return ResponseEntity.ok(userData);
    }

    @PostMapping("/createUser")
    public ResponseEntity<UserData> createUser(@RequestBody UserData userData) throws BadRequestException {
        UserData userDataCreated = userService.create(userData);
        URI location = URI.create("/api/userService/createdUser" + userDataCreated.getUserDataId());
        return  ResponseEntity.created(location).body(userDataCreated);
    }

    @DeleteMapping("/deleteById/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUserById(@PathVariable Long id) throws BadRequestException {
        userService.delete(id);
    }
}
