package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Company;
import com.codewalnut.ats.domain.CompanyMember;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.CompanyDtos.CompanyOption;
import com.codewalnut.ats.dto.CompanyDtos.CompanyView;
import com.codewalnut.ats.dto.CompanyDtos.CreateCompanyRequest;
import com.codewalnut.ats.dto.CompanyDtos.CurrentCompany;
import com.codewalnut.ats.dto.CompanyDtos.UpdateCompanyRequest;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.repository.CompanyRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.Members;
import com.codewalnut.ats.security.ViewAs;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Companies on the platform (ADR-0034): the platform console for platform admins, and the company switcher for
 * people who belong to more than one company. Not transactional at the method level: work for another company
 * runs in its own transaction as that company.
 */
@Service
@RequiredArgsConstructor
public class CompanyService {

    private static final Pattern DOMAIN = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9-]+)+");

    private final CompanyRepository companyRepository;
    private final CompanyMemberRepository memberRepository;
    private final AppUserRepository userRepository;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final TransactionTemplate transactions;
    private final QuestionBankService questionBank;
    private final OnboardingTypeService onboardingTypes;

    public Optional<CurrentCompany> current() {
        return CompanyContext.current().flatMap(companyRepository::findById)
                .map(c -> new CurrentCompany(c.getId(), c.getName(), c.getSlug(), c.modulesView()));
    }

    public List<CompanyOption> companiesOf(AppUser user) {
        return members.companiesOf(user.getId()).stream().map(c -> new CompanyOption(c.getId(), c.getName())).toList();
    }

    /** Switches the session to another company the person is an active member of; leaves any "view as". */
    public CompanyOption switchTo(AppUser user, UUID companyId) {
        if (ViewAs.active()) {
            throw new IllegalArgumentException("companyId: stop viewing as someone before switching company");
        }
        Company company = members.activeMembership(companyId, user.getId())
                .flatMap(m -> companyRepository.findById(companyId))
                .orElseThrow(() -> new NotFoundException("Company not found"));
        CompanyContext.select(company.getId());
        transactions.executeWithoutResult(status -> {
            AppUser stored = userRepository.findById(user.getId()).orElseThrow();
            stored.setLastCompanyId(company.getId());
            auditService.record(stored, AuditAction.COMPANY_SWITCHED, "Company", company.getId(),
                    Map.of("company", company.getSlug()));
        });
        return new CompanyOption(company.getId(), company.getName());
    }

    // ---- Platform console (platform admins) ----

    public List<CompanyView> list(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_PLATFORM);
        return companyRepository.findAllByOrderByNameAsc().stream().map(this::view).toList();
    }

    /** Creates a company with its modules and domains, and its first admin (an existing or new user). */
    public CompanyView create(AppUser actor, CreateCompanyRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_PLATFORM);
        String slug = request.slug().trim().toLowerCase(Locale.ROOT);
        if (companyRepository.existsBySlug(slug)) {
            throw new ConflictException("A company with this short name already exists");
        }
        Set<String> domains = domains(request.domains(), null);
        Company company = companyRepository.save(Company.builder()
                .name(request.name().trim())
                .slug(slug)
                .modules(request.modules().isEmpty() ? EnumSet.noneOf(com.codewalnut.ats.domain.ProductModule.class)
                        : EnumSet.copyOf(request.modules()))
                .domains(domains)
                .build());
        String adminEmail = request.adminEmail().trim().toLowerCase(Locale.ROOT);
        CompanyContext.runAs(company.getId(), () -> transactions.executeWithoutResult(status -> {
            AppUser admin = userRepository.findByEmail(adminEmail).orElseGet(() -> userRepository.save(
                    AppUser.builder().email(adminEmail).name(request.adminName()).lastCompanyId(company.getId()).build()));
            memberRepository.save(CompanyMember.builder().user(admin).roles(EnumSet.of(Role.ADMIN)).build());
            auditService.record(actor, AuditAction.COMPANY_CREATED, "Company", company.getId(),
                    Map.of("slug", slug, "modules", company.modulesView(), "admin", adminEmail));
            onboardingTypes.seedDefaults(); // ONB-18: every company starts with the default task types
        }));
        if (company.getModules().contains(com.codewalnut.ats.domain.ProductModule.HIRE)) {
            questionBank.loadBuiltIn(company.getId());
        }
        return view(companyRepository.findById(company.getId()).orElseThrow());
    }

    public CompanyView update(AppUser actor, UUID id, UpdateCompanyRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_PLATFORM);
        Map<String, Object> changes = new LinkedHashMap<>();
        Company saved = transactions.execute(status -> {
            Company company = companyRepository.findById(id).orElseThrow(() -> new NotFoundException("Company not found"));
            if (request.name() != null && !request.name().isBlank() && !request.name().trim().equals(company.getName())) {
                changes.put("name", Map.of("from", company.getName(), "to", request.name().trim()));
                company.setName(request.name().trim());
            }
            if (request.status() != null && request.status() != company.getStatus()) {
                if (id.equals(CompanyContext.home()) && request.status() != com.codewalnut.ats.domain.CompanyStatus.ACTIVE) {
                    throw new IllegalArgumentException("status: the platform's home company cannot be suspended");
                }
                changes.put("status", Map.of("from", company.getStatus(), "to", request.status()));
                company.setStatus(request.status());
            }
            if (request.modules() != null && !request.modules().equals(company.modulesView())) {
                changes.put("modules", Map.of("from", company.modulesView(), "to", request.modules()));
                company.getModules().clear();
                company.getModules().addAll(request.modules());
            }
            if (request.domains() != null) {
                Set<String> domains = domains(request.domains(), id);
                if (!domains.equals(new TreeSet<>(company.getDomains()))) {
                    changes.put("domains", Map.of("from", new TreeSet<>(company.getDomains()), "to", domains));
                    company.getDomains().clear();
                    company.getDomains().addAll(domains);
                }
            }
            return company;
        });
        if (changes.containsKey("modules") && saved.getModules().contains(com.codewalnut.ats.domain.ProductModule.HIRE)) {
            questionBank.loadBuiltIn(id);
        }
        if (!changes.isEmpty()) {
            CompanyContext.runAs(id, () -> auditService.record(actor, AuditAction.COMPANY_UPDATED, "Company", id, changes));
        }
        return view(saved);
    }

    private Set<String> domains(List<String> raw, UUID companyId) {
        Set<String> domains = new TreeSet<>();
        for (String value : raw == null ? List.<String>of() : raw) {
            String domain = value.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
            if (!DOMAIN.matcher(domain).matches()) {
                throw new IllegalArgumentException("domains: " + value + " is not a domain like example.com");
            }
            companyRepository.findByDomain(domain).filter(other -> !other.getId().equals(companyId)).ifPresent(other -> {
                throw new ConflictException(domain + " already belongs to another company");
            });
            domains.add(domain);
        }
        return domains;
    }

    private CompanyView view(Company company) {
        long active = CompanyContext.runAs(company.getId(), () -> memberRepository.countByActiveTrue());
        return new CompanyView(company.getId(), company.getName(), company.getSlug(), company.getStatus(),
                company.modulesView(), List.copyOf(new TreeSet<>(company.getDomains())), active, company.getCreatedAt());
    }
}
