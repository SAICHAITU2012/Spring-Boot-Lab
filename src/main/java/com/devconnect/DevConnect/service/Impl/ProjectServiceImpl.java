package com.devconnect.DevConnect.service.Impl;

import com.devconnect.DevConnect.dto.project.CreateProjectRequestDTO;
import com.devconnect.DevConnect.dto.project.PatchProjectRequestDTO;
import com.devconnect.DevConnect.dto.project.ProjectResponseDTO;
import com.devconnect.DevConnect.dto.project.UpdateProjectRequestDTO;
import com.devconnect.DevConnect.exception.ResourceNotFoundException;
import com.devconnect.DevConnect.model.Developer;
import com.devconnect.DevConnect.model.Project;
import com.devconnect.DevConnect.model.ProjectMember;
import com.devconnect.DevConnect.model.ProjectMemberRole;
import com.devconnect.DevConnect.model.Skill;
import com.devconnect.DevConnect.repository.DeveloperRepository;
import com.devconnect.DevConnect.repository.ProjectRepository;
import com.devconnect.DevConnect.repository.SkillRepository;
import com.devconnect.DevConnect.service.ProjectService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class ProjectServiceImpl implements ProjectService {

    private final ProjectRepository projectRepository;
    private final DeveloperRepository developerRepository;
    private final SkillRepository skillRepository;

    public ProjectServiceImpl(
            ProjectRepository projectRepository,
            DeveloperRepository developerRepository,
            SkillRepository skillRepository) {
        this.projectRepository = projectRepository;
        this.developerRepository = developerRepository;
        this.skillRepository = skillRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponseDTO> getAllProjects() {
        return projectRepository.findAll()
                .stream()
                .map(ProjectResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProjectResponseDTO getProjectById(Long id) {
        Project project = projectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Project", "id", id));

        return ProjectResponseDTO.from(project);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponseDTO> getProjectsBySkill(String skill) {
        if (skill == null || skill.isBlank()) {
            return List.of();
        }
        return projectRepository.findProjectsBySkill(skill.trim())
                .stream()
                .map(ProjectResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectResponseDTO> getProjectsByDeveloperId(Long developerId) {
        if (!developerRepository.existsById(developerId)) {
            throw new ResourceNotFoundException("Developer", "id", developerId);
        }

        return projectRepository.findProjectsByDeveloperId(developerId)
                .stream()
                .map(ProjectResponseDTO::from)
                .toList();
    }

    @Override
    @Transactional
    public ProjectResponseDTO createProject(CreateProjectRequestDTO request) {
        requireNonBlank(request.getProjectTitle(), "Project title is required");
        requireNonBlank(request.getDescription(), "Project description is required");
        if (request.getOwnerId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Owner ID is required");
        }

        Developer owner = developerRepository.findById(request.getOwnerId())
                .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", request.getOwnerId()));

        String title = request.getProjectTitle().trim();
        String githubUrl = normalizeOptional(request.getGithubUrl());

        if (projectRepository.existsByProjectTitleIgnoreCaseAndOwner_DeveloperId(title, owner.getDeveloperId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A project with this title already exists for the specified owner"
            );
        }
        if (githubUrl != null && projectRepository.existsByGithubUrlIgnoreCase(githubUrl)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A project with this GitHub URL already exists"
            );
        }

        Project project = new Project();
        project.setProjectTitle(title);
        project.setDescription(request.getDescription().trim());
        project.setOwner(owner);
        project.setGithubUrl(githubUrl);
        project.setTechStack(resolveSkills(request.getTechStack()));
        syncMembers(project, owner, request.getMemberIds());

        Project saved = projectRepository.save(project);
        return ProjectResponseDTO.from(saved);
    }

    @Override
    @Transactional
    public ProjectResponseDTO replaceProject(Long id, UpdateProjectRequestDTO request) {
        Project existing = projectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Project", "id", id));

        requireNonBlank(request.getProjectTitle(), "Project title is required");
        requireNonBlank(request.getDescription(), "Project description is required");
        if (request.getOwnerId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Owner ID is required");
        }

        Developer owner = developerRepository.findById(request.getOwnerId())
                .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", request.getOwnerId()));

        String title = request.getProjectTitle().trim();
        String githubUrl = normalizeOptional(request.getGithubUrl());

        if (projectRepository.existsByProjectTitleIgnoreCaseAndOwner_DeveloperIdAndProjectIdNot(
                title, owner.getDeveloperId(), id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Another project with this title already exists for the specified owner"
            );
        }
        if (githubUrl != null && projectRepository.existsByGithubUrlIgnoreCaseAndProjectIdNot(githubUrl, id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Another project with this GitHub URL already exists"
            );
        }

        existing.setProjectTitle(title);
        existing.setDescription(request.getDescription().trim());
        existing.setOwner(owner);
        existing.setGithubUrl(githubUrl);
        existing.setTechStack(resolveSkills(request.getTechStack()));
        syncMembers(existing, owner, request.getMemberIds());

        Project updated = projectRepository.saveAndFlush(existing);
        return ProjectResponseDTO.from(updated);
    }

    @Override
    @Transactional
    public ProjectResponseDTO updateProject(Long id, PatchProjectRequestDTO request) {
        Project existing = projectRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Project", "id", id));

        Developer targetOwner = existing.getOwner();
        if (request.getOwnerId() != null) {
            targetOwner = developerRepository.findById(request.getOwnerId())
                    .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", request.getOwnerId()));
        }

        String targetTitle = existing.getProjectTitle();
        if (request.getProjectTitle() != null) {
            requireNonBlank(request.getProjectTitle(), "Project title must not be blank");
            targetTitle = request.getProjectTitle().trim();
        }

        if (request.getProjectTitle() != null || request.getOwnerId() != null) {
            if (projectRepository.existsByProjectTitleIgnoreCaseAndOwner_DeveloperIdAndProjectIdNot(
                    targetTitle, targetOwner.getDeveloperId(), id)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Another project with this title already exists for the specified owner"
                );
            }
            existing.setProjectTitle(targetTitle);
            existing.setOwner(targetOwner);
        }

        if (request.getDescription() != null) {
            requireNonBlank(request.getDescription(), "Project description must not be blank");
            existing.setDescription(request.getDescription().trim());
        }

        if (request.getGithubUrl() != null) {
            String githubUrl = normalizeOptional(request.getGithubUrl());
            if (githubUrl != null && projectRepository.existsByGithubUrlIgnoreCaseAndProjectIdNot(githubUrl, id)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Another project with this GitHub URL already exists"
                );
            }
            existing.setGithubUrl(githubUrl);
        }

        if (request.getTechStack() != null) {
            existing.setTechStack(resolveSkills(request.getTechStack()));
        }

        if (request.getMemberIds() != null) {
            syncMembers(existing, targetOwner, request.getMemberIds());
        }

        Project updated = projectRepository.saveAndFlush(existing);
        return ProjectResponseDTO.from(updated);
    }

    private void syncMembers(Project project, Developer owner, List<Long> memberIds) {
        Set<Long> desiredIds = new LinkedHashSet<>();
        if (memberIds != null) {
            for (Long memberId : memberIds) {
                if (memberId != null) {
                    desiredIds.add(memberId);
                }
            }
        }

        project.getMembers().removeIf(member -> !desiredIds.contains(member.getDeveloper().getDeveloperId()));

        Set<Long> existingMemberIds = new HashSet<>();
        for (ProjectMember member : project.getMembers()) {
            existingMemberIds.add(member.getDeveloper().getDeveloperId());
        }

        for (Long memberId : desiredIds) {
            if (!existingMemberIds.contains(memberId)) {
                Developer memberDev = developerRepository.findById(memberId)
                        .orElseThrow(() -> new ResourceNotFoundException("Developer", "id", memberId));
                ProjectMemberRole role = memberId.equals(owner.getDeveloperId())
                        ? ProjectMemberRole.OWNER
                        : ProjectMemberRole.CONTRIBUTOR;
                project.getMembers().add(new ProjectMember(memberDev, project, role));
            }
        }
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
