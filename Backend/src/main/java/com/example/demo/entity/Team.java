
package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "teams")
@Getter
@Setter
public class Team {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    private String description;

    // HONEYPOT, IDENTITY_ACCESS, NETWORK_SECURITY, ENDPOINT_SECURITY,
    // INFRASTRUCTURE or GENERAL. Used to recommend a team for new incidents.
    @Column(name = "specialization", length = 100)
    private String specialization;

    @ManyToMany(mappedBy = "teams")
    private Set<User> users = new HashSet<>();
}
