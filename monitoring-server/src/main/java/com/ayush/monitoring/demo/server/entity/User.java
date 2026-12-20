package com.ayush.monitoring.demo.server.entity;

import lombok.Data;

import java.util.Date;

@Data
public class User {
    private String name;
    private String email;
    private String hashedPassword;
    private Date createdAt;
}
