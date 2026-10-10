package com.terranova.service;

import com.terranova.dto.response.PageResponse;
import com.terranova.dto.response.UserResponse;
import com.terranova.exception.BadRequestException;
import com.terranova.exception.NotFoundException;
import com.terranova.model.Role;
import com.terranova.model.User;
import com.terranova.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Admin user management: search and (de)activation. */
@Service
public class UserAdminService {

    private final UserRepository userRepository;
    private final MongoTemplate mongoTemplate;

    public UserAdminService(UserRepository userRepository, MongoTemplate mongoTemplate) {
        this.userRepository = userRepository;
        this.mongoTemplate = mongoTemplate;
    }

    public PageResponse<UserResponse> search(String q, Role role, int page, int size) {
        List<Criteria> criteria = new ArrayList<>();
        if (q != null && !q.isBlank()) {
            String rx = Pattern.quote(q.trim());
            criteria.add(new Criteria().orOperator(
                    Criteria.where("name").regex(rx, "i"),
                    Criteria.where("email").regex(rx, "i"),
                    Criteria.where("phone").regex(rx, "i")));
        }
        if (role != null) {
            criteria.add(Criteria.where("role").is(role));
        }
        Criteria where = criteria.isEmpty() ? new Criteria() : new Criteria().andOperator(criteria);
        long total = mongoTemplate.count(new Query(where), User.class);
        List<User> users = mongoTemplate.find(new Query(where)
                .with(PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"))), User.class);
        return PageResponse.of(users, UserResponse::from, page, size, total);
    }

    public UserResponse setActive(String adminId, String userId, boolean active) {
        User user = userRepository.findById(userId).orElseThrow(() -> NotFoundException.of("User", userId));
        if (!active && user.getId().equals(adminId)) {
            throw new BadRequestException("You cannot deactivate your own account");
        }
        user.setActive(active);
        return UserResponse.from(userRepository.save(user));
    }
}
