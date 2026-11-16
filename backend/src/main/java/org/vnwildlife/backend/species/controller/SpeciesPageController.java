package org.vnwildlife.backend.species.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import jakarta.validation.Validator;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.vnwildlife.backend.species.dto.*;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import org.vnwildlife.backend.species.service.SpeciesService;
import java.security.Principal;
import java.util.UUID;

@Controller
@RequestMapping("/admin/species")
public class SpeciesPageController {
    private final SpeciesService service;
    private final Validator validator;

    public SpeciesPageController(SpeciesService service, Validator validator) {
        this.service = service;
        this.validator = validator;
    }

    @InitBinder("speciesForm")
    public void configureFormBinding(WebDataBinder binder) {
        // Chỉ nhận các trường có trên form; không cho bind thuộc tính quản lý nội bộ.
        binder.setAllowedFields("displayName", "animalGroup", "localNames", "scientificName", "summary",
                "descriptionHtml", "identificationFeatures", "habitat", "distributionText", "conservationStatus",
                "conservationSource", "dangerStatus", "hazardTags", "dangerDescription", "safetyAdvice",
                "referenceSources", "locationVisibility", "active");
    }

    @ModelAttribute
    public void addCommonAttributes(Model model, Principal principal) {
        model.addAttribute("email", principal.getName());
        model.addAttribute("pageTitle", "Động vật");
    }

    @GetMapping
    public String list(@RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "20") int size,
                       @RequestParam(required = false) String keyword,
                       @RequestParam(required = false) Boolean active,
                       @RequestParam(required = false) AnimalGroup animalGroup, Model model) {
        // Tương tự Servlet đặt request attribute rồi forward sang JSP: dữ liệu đã có trong HTML.
        var result = service.search(page, size, keyword, active, animalGroup);
        if (page > 0 && page >= result.getTotalPages()) {
            result = service.search(Math.max(0, result.getTotalPages() - 1), size, keyword, active, animalGroup);
        }
        model.addAttribute("speciesPage", result);
        model.addAttribute("keyword", keyword);
        model.addAttribute("activeFilter", active);
        model.addAttribute("animalGroupFilter", animalGroup);
        return "admin/species/list";
    }

    @GetMapping("/new")
    public String create(Model model) {
        model.addAttribute("speciesForm", new SpeciesForm());
        return prepareForm(null, model);
    }

    @GetMapping("/{id}/edit")
    public String edit(@PathVariable UUID id, Model model) {
        SpeciesDetailResponse species = service.getById(id);
        model.addAttribute("speciesForm", SpeciesForm.from(species));
        return prepareForm(species, model);
    }

    @PostMapping
    public String create(@ModelAttribute("speciesForm") SpeciesForm form, BindingResult errors,
                         @RequestParam(required = false) MultipartFile coverImage,
                         Model model, RedirectAttributes redirect) {
        return save(null, form, errors, coverImage, model, redirect);
    }

    @PostMapping("/{id}/edit")
    public String update(@PathVariable UUID id, @ModelAttribute("speciesForm") SpeciesForm form,
                         BindingResult errors, @RequestParam(required = false) MultipartFile coverImage,
                         Model model, RedirectAttributes redirect) {
        return save(id, form, errors, coverImage, model, redirect);
    }

    private String save(UUID id, SpeciesForm form, BindingResult errors, MultipartFile coverImage,
                        Model model, RedirectAttributes redirect) {
        SpeciesDetailResponse existing = id == null ? null : service.getById(id);
        if (!errors.hasErrors()) {
            validator.validate(form.toRequest()).forEach(violation -> {
                String field = violation.getPropertyPath().toString().split("\\[", 2)[0];
                errors.rejectValue(field, "Invalid", violation.getMessage());
            });
        }
        if (errors.hasErrors()) return prepareForm(existing, model);
        SpeciesDetailResponse saved;
        try {
            saved = id == null ? service.create(form.toRequest()) : service.update(id, form.toRequest());
        } catch (ResponseStatusException exception) {
            if (!exception.getStatusCode().is4xxClientError() || exception.getStatusCode().value() == 404) throw exception;
            errors.reject("Invalid", exception.getReason());
            return prepareForm(existing, model);
        }
        if (coverImage != null && !coverImage.isEmpty()) {
            try {
                service.uploadCover(saved.id(), coverImage);
            } catch (ResponseStatusException exception) {
                redirect.addFlashAttribute("errorMessage", "Thông tin đã lưu nhưng ảnh chưa được cập nhật. "
                        + exception.getReason() + ". Vui lòng chọn lại ảnh.");
                return "redirect:/admin/species/" + saved.id() + "/edit";
            }
        }
        redirect.addFlashAttribute("successMessage", "Đã lưu thông tin động vật.");
        return "redirect:/admin/species/" + saved.id();
    }

    private String prepareForm(SpeciesDetailResponse species, Model model) {
        model.addAttribute("editing", species != null);
        model.addAttribute("species", species);
        return "admin/species/form";
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable UUID id, Model model) {
        model.addAttribute("species", service.getById(id));
        return "admin/species/detail";
    }
}
