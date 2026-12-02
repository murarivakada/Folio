package com.example.module1_Api.identity;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("dev & !test")
public class DevelopmentAccountSeeder implements ApplicationRunner {
    private final UserService users;
    private final String authorPassword;
    private final String reviewerPassword;

    public DevelopmentAccountSeeder(UserService users,
                                   @Value("${DEV_AUTHOR_PASSWORD}") String authorPassword,
                                   @Value("${DEV_REVIEWER_PASSWORD}") String reviewerPassword) {
        this.users = users;
        this.authorPassword = authorPassword;
        this.reviewerPassword = reviewerPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        users.seedDevelopmentAccounts(authorPassword, reviewerPassword);
    }
}
