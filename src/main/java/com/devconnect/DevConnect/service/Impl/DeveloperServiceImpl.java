package com.devconnect.DevConnect.service.Impl;

import com.devconnect.DevConnect.dto.developer.CreateDeveloperRequestDTO;
import com.devconnect.DevConnect.dto.developer.DeveloperResponseDTO;
import com.devconnect.DevConnect.dto.developer.PatchDeveloperRequestDTO;
import com.devconnect.DevConnect.dto.developer.UpdateDeveloperRequestDTO;
import com.devconnect.DevConnect.exception.ResourceNotFoundException;
import com.devconnect.DevConnect.model.Developer;
import com.devconnect.DevConnect.model.Skill;
import com.devconnect.DevConnect.repository.DeveloperRepository;
import com.devconnect.DevConnect.repository.SkillRepository;
import com.devconnect.DevConnect.service.DeveloperService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class DeveloperServiceImpl implements DeveloperService {

    private final DeveloperRepository developerRepository;
    private final SkillRepository skillRepository;

    public DeveloperServiceImpl(DeveloperRepository developerRepository, SkillRepository skillRepository) {
        this.developerRepository = developerRepository;
        this.skillRepository = skillRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeveloperResponseDTO> getAllDevelopers() {
        return developerRepository.findAll()
                .stream()
                .map(DeveloperResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public DeveloperResponseDTO getDeveloperById(Long developerId) {
        Developer developer = developerRepository.findById(developerId)
                .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", developerId));

        return DeveloperResponseDTO.from(developer);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeveloperResponseDTO> getDevelopersBySkill(String skill) {
        if (skill == null || skill.isBlank()) {
            return List.of();
        }
        return developerRepository.getDeveloperBySkill(skill.trim())
                .stream()
                .map(DeveloperResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional
    public DeveloperResponseDTO createDeveloper(CreateDeveloperRequestDTO request) {
        String email = request.getEmail().trim();
        String phoneNumber = request.getPhoneNumber().trim();

        if (developerRepository.existsByEmailOrPhoneNumber(email, phoneNumber)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Developer already exists with the provided email or phone number"
            );
        }

        Developer newDeveloper = new Developer();
        newDeveloper.setName(request.getName().trim());
        newDeveloper.setEmail(email);
        newDeveloper.setPhoneNumber(phoneNumber);
        newDeveloper.setBio(request.getBio().trim());
        newDeveloper.setYearsOfExperience(request.getYearsOfExperience());
        newDeveloper.setLinkedInURL(normalizeOptional(request.getLinkedInUrl()));
        newDeveloper.setGitHubURL(normalizeOptional(request.getGithubUrl()));
        newDeveloper.setSkills(resolveSkills(request.getSkills()));

        Developer savedDeveloper = developerRepository.save(newDeveloper);
        return DeveloperResponseDTO.from(savedDeveloper);
    }

    @Override
    @Transactional
    public DeveloperResponseDTO replaceDeveloper(Long developerId, UpdateDeveloperRequestDTO request) {
        Developer existing = developerRepository.findById(developerId)
                .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", developerId));

        requireNonBlank(request.getName(), "Name is required");
        requireNonBlank(request.getEmail(), "Email is required");
        requireNonBlank(request.getPhoneNumber(), "Phone number is required");
        requireNonBlank(request.getBio(), "Bio is required");

        String email = request.getEmail().trim();
        String phoneNumber = request.getPhoneNumber().trim();

        if (developerRepository.existsByEmailAndDeveloperIdNot(email, developerId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already in use by another developer");
        }
        if (developerRepository.existsByPhoneNumberAndDeveloperIdNot(phoneNumber, developerId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Phone number is already in use by another developer");
        }

        existing.setName(request.getName().trim());
        existing.setEmail(email);
        existing.setPhoneNumber(phoneNumber);
        existing.setBio(request.getBio().trim());
        existing.setYearsOfExperience(request.getYearsOfExperience());
        existing.setGitHubURL(normalizeOptional(request.getGithubUrl()));
        existing.setLinkedInURL(normalizeOptional(request.getLinkedInUrl()));
        existing.setSkills(resolveSkills(request.getSkills()));

        Developer updated = developerRepository.saveAndFlush(existing);
        return DeveloperResponseDTO.from(updated);
    }

    @Override
    @Transactional
    public DeveloperResponseDTO updateDeveloper(Long developerId, PatchDeveloperRequestDTO request) {
        Developer existing = developerRepository.findById(developerId)
                .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", developerId));

        if (request.getName() != null) {
            requireNonBlank(request.getName(), "Name must not be blank");
            existing.setName(request.getName().trim());
        }

        if (request.getEmail() != null) {
            requireNonBlank(request.getEmail(), "Email must not be blank");
            String email = request.getEmail().trim();
            if (developerRepository.existsByEmailAndDeveloperIdNot(email, developerId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already in use by another developer");
            }
            existing.setEmail(email);
        }

        if (request.getPhoneNumber() != null) {
            requireNonBlank(request.getPhoneNumber(), "Phone number must not be blank");
            String phoneNumber = request.getPhoneNumber().trim();
            if (developerRepository.existsByPhoneNumberAndDeveloperIdNot(phoneNumber, developerId)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Phone number is already in use by another developer");
            }
            existing.setPhoneNumber(phoneNumber);
        }

        if (request.getBio() != null) {
            requireNonBlank(request.getBio(), "Bio must not be blank");
            existing.setBio(request.getBio().trim());
        }

        if (request.getYearsOfExperience() != null) {
            existing.setYearsOfExperience(request.getYearsOfExperience());
        }

        if (request.getGithubUrl() != null) {
            existing.setGitHubURL(normalizeOptional(request.getGithubUrl()));
        }

        if (request.getLinkedInUrl() != null) {
            existing.setLinkedInURL(normalizeOptional(request.getLinkedInUrl()));
        }

        if (request.getSkills() != null) {
            existing.setSkills(resolveSkills(request.getSkills()));
        }

        Developer updated = developerRepository.saveAndFlush(existing);
        return DeveloperResponseDTO.from(updated);
    }

    private List<Skill> resolveSkills(List<String> skillNames) {
        List<Skill> resolved = new ArrayList<>();
        if (skillNames == null) {
            return resolved;
        }
        Set<String> seen = new HashSet<>();
        for (String rawName : skillNames) {
            if (rawName == null || rawName.isBlank()) {
                continue;
            }
            String trimmed = rawName.trim();
            if (!seen.add(trimmed.toLowerCase())) {
                continue;
            }
            Skill skill = skillRepository.findFirstByNameIgnoreCase(trimmed)
                    .orElseGet(() -> skillRepository.save(new Skill(trimmed, "General")));
            resolved.add(skill);
        }
        return resolved;
    }

    private void requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
