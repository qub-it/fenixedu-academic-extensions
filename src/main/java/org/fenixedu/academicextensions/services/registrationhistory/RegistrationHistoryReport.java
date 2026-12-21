package org.fenixedu.academicextensions.services.registrationhistory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.fenixedu.academic.domain.Country;
import org.fenixedu.academic.domain.Degree;
import org.fenixedu.academic.domain.DegreeCurricularPlan;
import org.fenixedu.academic.domain.Enrolment;
import org.fenixedu.academic.domain.EnrolmentEvaluation;
import org.fenixedu.academic.domain.ExecutionInterval;
import org.fenixedu.academic.domain.ExecutionYear;
import org.fenixedu.academic.domain.Grade;
import org.fenixedu.academic.domain.Person;
import org.fenixedu.academic.domain.PhotoState;
import org.fenixedu.academic.domain.Photograph;
import org.fenixedu.academic.domain.SchoolClass;
import org.fenixedu.academic.domain.StudentCurricularPlan;
import org.fenixedu.academic.domain.candidacy.IngressionType;
import org.fenixedu.academic.domain.contacts.PhysicalAddress;
import org.fenixedu.academic.domain.curricularRules.prescription.PrescriptionConfig;
import org.fenixedu.academic.domain.curricularRules.prescription.PrescriptionEntry;
import org.fenixedu.academic.domain.degree.DegreeType;
import org.fenixedu.academic.domain.degreeStructure.BranchType;
import org.fenixedu.academic.domain.degreeStructure.ProgramConclusion;
import org.fenixedu.academic.domain.exceptions.AcademicExtensionsDomainException;
import org.fenixedu.academic.domain.log.EnrolmentLog;
import org.fenixedu.academic.domain.organizationalStructure.Unit;
import org.fenixedu.academic.domain.person.Gender;
import org.fenixedu.academic.domain.person.identificationDocument.IdentificationDocument;
import org.fenixedu.academic.domain.student.PrecedentDegreeInformation;
import org.fenixedu.academic.domain.student.Registration;
import org.fenixedu.academic.domain.student.RegistrationDataByExecutionYear;
import org.fenixedu.academic.domain.student.RegistrationProtocol;
import org.fenixedu.academic.domain.student.RegistrationRegimeType;
import org.fenixedu.academic.domain.student.RegistrationServices;
import org.fenixedu.academic.domain.student.ResearchArea;
import org.fenixedu.academic.domain.student.Student;
import org.fenixedu.academic.domain.student.StudentStatute;
import org.fenixedu.academic.domain.student.curriculum.CurriculumConfigurationInitializer.CurricularYearResult;
import org.fenixedu.academic.domain.student.curriculum.ICurriculum;
import org.fenixedu.academic.domain.student.curriculum.ICurriculumEntry;
import org.fenixedu.academic.domain.student.registrationStates.RegistrationState;
import org.fenixedu.academic.domain.student.services.StatuteServices;
import org.fenixedu.academic.domain.studentCurriculum.Credits;
import org.fenixedu.academic.domain.studentCurriculum.Dismissal;
import org.fenixedu.academic.domain.studentCurriculum.ExternalCurriculumGroup;
import org.fenixedu.academic.dto.student.RegistrationConclusionBean;
import org.fenixedu.academic.util.Bundle;
import org.fenixedu.academicextensions.util.AcademicExtensionsUtil;
import org.fenixedu.academictreasury.domain.customer.PersonCustomer;
import org.fenixedu.academictreasury.domain.event.AcademicTreasuryEvent;
import org.fenixedu.academictreasury.services.TuitionServices;
import org.fenixedu.bennu.core.domain.UserProfile;
import org.fenixedu.bennu.core.i18n.BundleUtil;
import org.fenixedu.treasury.domain.document.DebitEntry;
import org.fenixedu.treasury.domain.settings.TreasurySettings;
import org.joda.time.DateTime;
import org.joda.time.LocalDate;
import org.joda.time.YearMonthDay;
import org.joda.time.format.DateTimeFormat;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;

public class RegistrationHistoryReport implements Comparable<RegistrationHistoryReport> {

    private Collection<Enrolment> enrolments;

    private ExecutionYear executionYear;

    private Registration registration;

    private Set<ProgramConclusion> programConclusionsToReport = Sets.newHashSet();

    private Map<ProgramConclusion, RegistrationConclusionBean> conclusionReports = Maps.newHashMap();

    private Integer curricularYear;

    private Integer previousYearCurricularYear;

    private Integer nextYearCurricularYear;

    private Integer enrolmentsCount;

    private RegistrationState lastRegistrationState;

    private BigDecimal enrolmentsCredits;

    private Integer extraCurricularEnrolmentsCount;

    private BigDecimal extraCurricularEnrolmentsCredits;

    private Integer standaloneEnrolmentsCount;

    private BigDecimal standaloneEnrolmentsCredits;

    private Integer affinityEnrolmentsCount;

    private BigDecimal affinityEnrolmentsCredits;

    private BigDecimal executionYearSimpleAverage;

    private BigDecimal executionYearWeightedAverage;

    private Boolean executionYearEnroledMandatoryFlunked;

    private Boolean executionYearEnroledMandatoryInAdvance;

    private BigDecimal executionYearCreditsMandatoryEnroled;

    private BigDecimal executionYearCreditsMandatoryApproved;

    private Boolean executionYearEnroledOptionalFlunked;

    private Boolean executionYearEnroledOptionalInAdvance;

    private BigDecimal executionYearCreditsOptionalEnroled;

    private BigDecimal executionYearCreditsOptionalApproved;

    private LocalDate executionYearConclusionDate;

    private BigDecimal currentAverage;

    private Integer numberApprovedCoursesForExecutionYear;

    private BigDecimal creditsApprovedCoursesForExecutionYear;

    private Integer numberFlunkedCoursesForExecutionYear;

    private BigDecimal creditsFlunkedCoursesForExecutionYear;

    private AcademicTreasuryEvent treasuryEvent;

    public RegistrationHistoryReport(final Registration registration, final ExecutionYear executionYear) {
        this.executionYear = executionYear;
        this.registration = registration;

        if (getRegistration().getRegistrationYear().isAfter(executionYear)) {
            throw new AcademicExtensionsDomainException("error.RegistrationHistoryReport.registration.starts.after.executionYear",
                    getStudent().getNumber().toString(), getDegree().getCode(), executionYear.getQualifiedName());
        }

    }

    @Override
    public int compareTo(final RegistrationHistoryReport o) {

        final Comparator<RegistrationHistoryReport> byYear =
                (x, y) -> ExecutionYear.COMPARATOR_BY_BEGIN_DATE.compare(x.getExecutionYear(), y.getExecutionYear());
        final Comparator<RegistrationHistoryReport> byDegreeType = (x, y) -> x.getDegreeType().compareTo(y.getDegreeType());
        final Comparator<RegistrationHistoryReport> byDegree =
                (x, y) -> Degree.COMPARATOR_BY_NAME.compare(x.getRegistration().getDegree(), y.getRegistration().getDegree());
        final Comparator<RegistrationHistoryReport> byDegreeCurricularPlan =
                (x, y) -> x.getStudentCurricularPlanName().compareTo(y.getStudentCurricularPlanName());
        final Comparator<RegistrationHistoryReport> byRegistrationNumber =
                (x, y) -> x.getRegistrationNumber().compareTo(y.getRegistrationNumber());

        return byYear.thenComparing(byDegreeType).thenComparing(byDegree).thenComparing(byDegreeCurricularPlan)
                .thenComparing(byRegistrationNumber).compare(this, o);
    }

    public ExecutionYear getExecutionYear() {
        return this.executionYear;
    }

    public Registration getRegistration() {
        return registration;
    }

    protected Degree getDegree() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getDegree();
    }

    private Student getStudent() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getStudent();
    }

    private Person getPerson() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getPerson();
    }

    public Collection<Enrolment> getEnrolments() {
        if (this.enrolments == null) {
            this.enrolments = Lists.newArrayList();

            final StudentCurricularPlan scp = getStudentCurricularPlan();
            if (scp != null) {
                scp.getEnrolmentsByExecutionYear(getExecutionYear()).stream().filter(e -> !e.isAnnulled())
                        .collect(Collectors.toCollection(() -> this.enrolments));
            }
        }

        return this.enrolments;
    }

    Collection<Enrolment> getEnrolmentsIncludingAnnuled() {

        final StudentCurricularPlan scp = getStudentCurricularPlan();
        if (scp != null) {
            return scp.getEnrolmentsByExecutionYear(getExecutionYear());
        }

        return Collections.emptySet();
    }

    public StudentCurricularPlan getStudentCurricularPlan() {
        return registration.findStudentCurricularPlan(getExecutionYear()).orElse(registration.getLastStudentCurricularPlan());
    }

    private DegreeCurricularPlan getDegreeCurricularPlan() {
        final StudentCurricularPlan scp = getStudentCurricularPlan();
        return scp == null ? null : scp.getDegreeCurricularPlan();
    }

    public boolean isReingression() {
        return registration.hasReingression(getExecutionYear());
    }

    public boolean getHasPreviousReingression() {
        return registration.getReingressions().stream().filter(ri -> ri.getExecutionYear().isBefore(getExecutionYear())).count()
                > 0;
    }

    public boolean getHasPreviousReingressionIncludingPrecedentRegistrations() {
        return Stream.concat(Stream.of(registration), registration.findNonConcludedPrecedentDegreeRegistrations())
                .flatMap(r -> r.getReingressions().stream()).filter(ri -> ri.getExecutionYear().isBefore(getExecutionYear()))
                .count() > 0;
    }

    public LocalDate getEnrolmentDate() {

        final Optional<RegistrationDataByExecutionYear> dataByYear = registration.getRegistrationDataByExecutionYearSet().stream()
                .filter(r -> r.getExecutionYear() == getExecutionYear()).findFirst();

        return dataByYear.isPresent() ? dataByYear.get().getEnrolmentDate() : null;
    }

    public String getPrimaryBranchName() {
        return getStudentCurricularPlan().getBranchCurriculumGroups().stream()
                .filter(b -> b.getDegreeModule().getBranchType() == BranchType.MAJOR).map(b -> b.getName().getContent())
                .collect(Collectors.joining(","));
    }

    public String getSecondaryBranchName() {
        return getStudentCurricularPlan().getBranchCurriculumGroups().stream()
                .filter(b -> b.getDegreeModule().getBranchType() == BranchType.MINOR).map(b -> b.getName().getContent())
                .collect(Collectors.joining(","));
    }

    public Collection<StudentStatute> getStudentStatutes() {
        final Set<StudentStatute> result = Sets.newHashSet();

        result.addAll(
                registration.getStudentStatutesSet().stream().filter(s -> s.isValidOnAnyExecutionPeriodFor(getExecutionYear()))
                        .collect(Collectors.toSet()));

        result.addAll(getStudent().getStudentStatutesSet().stream().filter(s -> s.getRegistration() == null)
                .filter(s -> s.isValidOnAnyExecutionPeriodFor(getExecutionYear())).collect(Collectors.toSet()));

        return result;
    }

    public String getStudentStatutesNames() {
        return getStudentStatutes().stream().map(s -> s.getType().getName().getContent()).collect(Collectors.joining(", "));
    }

    public String getStudentStatutesNamesAndDates() {
        return getStudentStatutes().stream().map(s -> {

            final String name = s.getType().getName().getContent();

            String dates = "";
            final ExecutionInterval beginInterval = s.getBeginExecutionInterval();
            if (beginInterval != null) {

                final ExecutionInterval endInterval = s.getEndExecutionInterval();
                if (endInterval == beginInterval) {
                    dates = BundleUtil.getString(Bundle.ENUMERATION, beginInterval.getAcademicPeriod().getAbbreviatedName()) + " "
                            + beginInterval.getChildOrder();
                }

            } else {

                final LocalDate begin = s.getBeginDate();
                if (begin != null) {
                    dates = begin.toString(DateTimeFormat.forPattern("yyyy-MM-dd"));

                    final LocalDate end = s.getEndDate();
                    if (end != null) {
                        dates = dates + "<>" + end.toString(DateTimeFormat.forPattern("yyyy-MM-dd"));
                    }
                }
            }

            return name + (dates.isEmpty() ? "" : " [" + dates + "]");

        }).collect(Collectors.joining(", "));
    }

    public boolean getHasEnrolmentsWithoutShifts() {
        return getRegistration().findValidAttendingExecutionCoursesFor(getExecutionYear())
                .filter(ec -> !ec.getShiftsSet().isEmpty()).anyMatch(ec -> registration.getShiftsFor(ec).isEmpty());
    }

    public LocalDate getFirstRegistrationStateDate() {
        final Registration registration = getRegistration();
        final RegistrationState state = registration == null ? null : registration.getFirstRegistrationState();
        return state == null ? null : state.getStateDate().toLocalDate();
    }

    public RegistrationState getLastRegistrationState() {
        if (lastRegistrationState == null) {
            lastRegistrationState = getRegistration().getLastRegistrationState(getExecutionYear());
        }

        return lastRegistrationState;
    }

    public Set<RegistrationState> getAllLastRegistrationStates() {
        return getRegistration().getRegistrationStates(executionYear);
    }

    public String getLastRegistrationStateType() {
        final RegistrationState state = getLastRegistrationState();
        return state == null ? null : state.getType().getName().getContent();
    }

    public String getLastRegistrationStateExecutionYear() {
        final RegistrationState state = getLastRegistrationState();
        return state == null ? null : state.getExecutionYear().getQualifiedName();
    }

    public String getLastRegistrationStateRemarks() {
        return Optional.ofNullable(getLastRegistrationState()).map(r -> r.getRemarks()).orElse(null);
    }

    public LocalDate getLastRegistrationStateDate() {
        final RegistrationState state = getLastRegistrationState();
        return state == null ? null : state.getStateDate().toLocalDate();
    }

    public DateTime getLastEnrolmentUpdateDateTime() {
        return registration.getCurriculumLineLogsSet().stream().filter(log -> log instanceof EnrolmentLog)
                .map(log -> log.getDateDateTime()).max(Comparator.naturalOrder()).orElse(null);
    }

    public boolean getHasAnyInactiveRegistrationStateForYear() {
        return getRegistration().getRegistrationStates(getExecutionYear()).stream().anyMatch(s -> !s.getType().getActive());
    }

    protected void addConclusion(ProgramConclusion programConclusion, RegistrationConclusionBean bean) {
        this.conclusionReports.put(programConclusion, bean);
    }

    protected void addEmptyConclusion(ProgramConclusion programConclusion) {
        this.conclusionReports.put(programConclusion, null);
    }

    public List<ProgramConclusion> getProgramConclusions() {
        return getConclusionReports().keySet().stream()
                .sorted(Comparator.comparing(ProgramConclusion::getName).thenComparing(ProgramConclusion::getDescription)
                        .thenComparing(ProgramConclusion::getExternalId)).collect(Collectors.toList());
    }

    public RegistrationConclusionBean getConclusionReportFor(ProgramConclusion programConclusion) {
        return getConclusionReports().get(programConclusion);
    }

    private Map<ProgramConclusion, RegistrationConclusionBean> getConclusionReports() {
        if (conclusionReports.isEmpty()) {
            RegistrationHistoryReportService.addConclusion(this);
        }

        return conclusionReports;
    }

    protected Set<ProgramConclusion> getProgramConclusionsToReport() {
        return this.programConclusionsToReport;
    }

    protected void setProgramConclusionsToReport(final Set<ProgramConclusion> input) {
        this.programConclusionsToReport = input;
    }

    public ConclusionReport getPartialConclusion() {
        return getConclusionReports().values().stream().filter(cr -> cr != null && !cr.getProgramConclusion().isTerminal())
                .findFirst().map(b -> new ConclusionReport(b)).orElse(ConclusionReport.empty());
    }

    public ConclusionReport getFinalConclusion() {
        return getConclusionReports().values().stream().filter(cr -> cr != null && cr.getProgramConclusion().isTerminal())
                .findFirst().map(b -> new ConclusionReport(b)).orElse(ConclusionReport.empty());
    }

    private ICurriculum getCurriculum() {
        return RegistrationServices.getCurriculum(getRegistration(), getExecutionYear());
    }

    public Integer getCurricularYear() {
        if (this.curricularYear == null) {
            final CurricularYearResult result = RegistrationServices.getCurricularYear(getRegistration(), getExecutionYear());
            this.curricularYear = result == null ? null : result.getResult();
        }

        return this.curricularYear;
    }

    public Integer getPreviousYearCurricularYear() {

        final ExecutionYear previous = getExecutionYear().getPreviousExecutionYear();
        if (registration.getRegistrationYear().isAfterOrEquals(getExecutionYear())
                || registration.getStudentCurricularPlan(previous) == null
                || registration.getStudentCurricularPlan(getExecutionYear()) == null) {

            return null;
        }

        if (this.previousYearCurricularYear == null) {
            final CurricularYearResult result = RegistrationServices.getCurricularYear(getRegistration(), previous);
            this.previousYearCurricularYear = result == null ? null : result.getResult();
        }

        return this.previousYearCurricularYear;
    }

    public Integer getNextYearCurricularYear() {
        if (this.nextYearCurricularYear == null) {
            final ExecutionYear next = getExecutionYear().getNextExecutionYear();
            final CurricularYearResult result = RegistrationServices.getCurricularYear(getRegistration(), next);
            this.nextYearCurricularYear = result == null ? null : result.getResult();
        }

        return this.nextYearCurricularYear;
    }

    public BigDecimal getEctsCredits() {
        return getCurriculum().getSumEctsCredits();
    }

    public String getAverage() {
        final ICurriculum curriculum = getCurriculum();
        final Grade rawGrade = curriculum == null ? null : curriculum.getRawGrade();
        return rawGrade == null ? null : rawGrade.getValue();
    }

    public boolean getHasDismissals() {
        return getStudentCurricularPlan().getCreditsSet().stream()
                .anyMatch(c -> c.getExecutionPeriod().getExecutionYear() == getExecutionYear());
    }

    public Collection<EnrolmentEvaluation> getImprovementEvaluations() {
        return executionYear.getExecutionPeriodsSet().stream().flatMap(ei -> ei.getEnrolmentEvaluationsSet().stream())
                .filter(ee -> ee.getEvaluationSeason().isImprovement() && ee.getRegistration() == registration && !ee.isAnnuled())
                .collect(Collectors.toSet());
    }

    public boolean getHasImprovementEvaluations() {
        return !getImprovementEvaluations().isEmpty();
    }

    public boolean getHasAnnulledEnrolments() {
        return getStudentCurricularPlan().getEnrolmentsSet().stream().filter(e -> e.getExecutionYear() == getExecutionYear())
                .anyMatch(e -> e.isAnnulled());
    }

    public int getEnrolmentsCount() {
        if (this.enrolmentsCount == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.enrolmentsCount;
    }

    protected void setEnrolmentsCount(final int input) {
        this.enrolmentsCount = input;
    }

    public BigDecimal getEnrolmentsCredits() {
        if (this.enrolmentsCredits == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.enrolmentsCredits;
    }

    protected void setEnrolmentsCredits(final BigDecimal input) {
        this.enrolmentsCredits = input;
    }

    public int getExtraCurricularEnrolmentsCount() {
        if (this.extraCurricularEnrolmentsCount == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.extraCurricularEnrolmentsCount;
    }

    protected void setExtraCurricularEnrolmentsCount(final int input) {
        this.extraCurricularEnrolmentsCount = input;
    }

    public BigDecimal getExtraCurricularEnrolmentsCredits() {
        if (this.extraCurricularEnrolmentsCredits == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.extraCurricularEnrolmentsCredits;
    }

    protected void setExtraCurricularEnrolmentsCredits(final BigDecimal input) {
        this.extraCurricularEnrolmentsCredits = input;
    }

    public int getStandaloneEnrolmentsCount() {
        if (this.standaloneEnrolmentsCount == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.standaloneEnrolmentsCount;
    }

    protected void setStandaloneEnrolmentsCount(final int input) {
        this.standaloneEnrolmentsCount = input;
    }

    public BigDecimal getStandaloneEnrolmentsCredits() {
        if (this.standaloneEnrolmentsCredits == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.standaloneEnrolmentsCredits;
    }

    protected void setStandaloneEnrolmentsCredits(final BigDecimal input) {
        this.standaloneEnrolmentsCredits = input;
    }

    public int getAffinityEnrolmentsCount() {
        if (this.affinityEnrolmentsCount == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.affinityEnrolmentsCount;
    }

    protected void setAffinityEnrolmentsCount(final int input) {
        this.affinityEnrolmentsCount = input;
    }

    public BigDecimal getAffinityEnrolmentsCredits() {
        if (this.affinityEnrolmentsCredits == null) {
            RegistrationHistoryReportService.addEnrolmentsAndCreditsCount(this);
        }

        return this.affinityEnrolmentsCredits;
    }

    protected void setAffinityEnrolmentsCredits(final BigDecimal input) {
        this.affinityEnrolmentsCredits = input;
    }

    public BigDecimal getExecutionYearSimpleAverage() {
        if (this.executionYearSimpleAverage == null) {
            this.executionYearSimpleAverage = RegistrationHistoryReportService.calculateExecutionYearSimpleAverage(this);
        }

        return this.executionYearSimpleAverage;
    }

    public BigDecimal getExecutionYearSimpleAverageWithDismissals() {
        List<BigDecimal> grades =
                RegistrationServices.getCurriculumAtEndOfYear(registration, executionYear).getCurriculumEntries().stream()
                        .filter(entry -> isApprovalInYear(entry, executionYear) && entry.getGrade().isNumeric())
                        .map(e -> e.getGrade().getNumericValue()).toList();

        if (grades.isEmpty()) {
            return BigDecimal.ZERO;
        }

        return grades.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(grades.size()), 3, RoundingMode.HALF_UP);
    }

    public BigDecimal getExecutionYearWeightedAverage() {
        if (this.executionYearWeightedAverage == null) {
            this.executionYearWeightedAverage = RegistrationHistoryReportService.calculateExecutionYearWeightedAverage(this);
        }

        return this.executionYearWeightedAverage;
    }

    public BigDecimal getExecutionYearWeightedAverageWithDismissals() {
        BigDecimal sumOfGradesWeighted = BigDecimal.ZERO;
        BigDecimal sumOfWeights = BigDecimal.ZERO;
        List<ICurriculumEntry> curriculumEntries =
                RegistrationServices.getCurriculumAtEndOfYear(registration, executionYear).getCurriculumEntries().stream()
                        .filter(entry -> isApprovalInYear(entry, executionYear) && entry.getGrade().isNumeric()).toList();

        for (ICurriculumEntry entry : curriculumEntries) {
            final BigDecimal weight = entry.getWeigthForCurriculum();
            sumOfWeights = sumOfWeights.add(weight);
            sumOfGradesWeighted = sumOfGradesWeighted.add(weight.multiply(entry.getGrade().getNumericValue()));
        }

        if (sumOfWeights.equals(BigDecimal.ZERO)) {
            return BigDecimal.ZERO;
        }

        return sumOfGradesWeighted.divide(sumOfWeights, 3, RoundingMode.HALF_UP);
    }

    public BigDecimal getExecutionYearApprovedCreditsForConclusionWithDismissals() {
        return RegistrationServices.getCurriculumAtEndOfYear(registration, executionYear).getCurricularYearEntries().stream()
                .filter(ce -> isApprovalInYear(ce, executionYear)).map(ICurriculumEntry::getEctsCreditsForCurriculum)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getExecutionYearApprovedCreditsForAverageWithDismissals() {
        return RegistrationServices.getCurriculumAtEndOfYear(registration, executionYear).getCurriculumEntries().stream()
                .filter(ce -> isApprovalInYear(ce, executionYear)).map(ICurriculumEntry::getEctsCreditsForCurriculum)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String getExecutionYearDismissalReasons() {
        return getStudentCurricularPlan().getCreditsSet().stream()
                .filter(c -> c.getExecutionInterval().getExecutionYear() == getExecutionYear()).map(Credits::getReason)
                .filter(Objects::nonNull).map(type -> type.getReason().getContent()).distinct().sorted()
                .collect(Collectors.joining(", "));
    }

    private boolean isApprovalInYear(ICurriculumEntry entry, ExecutionYear executionYear) {
        if (entry instanceof Dismissal dismissal) {
            final Credits credits = dismissal.getCredits();
            if (!credits.getIEnrolments().isEmpty()) {
                return credits.getIEnrolments().stream().allMatch(e -> e.getExecutionYear() == executionYear);
            }
        }

        return entry.getExecutionYear() == executionYear;
    }

    public Boolean getExecutionYearEnroledMandatoryFlunked() {
        if (this.executionYearEnroledMandatoryFlunked == null) {
            RegistrationHistoryReportService.addExecutionYearMandatoryCoursesData(this);
        }

        return this.executionYearEnroledMandatoryFlunked;
    }

    protected void setExecutionYearEnroledMandatoryFlunked(final boolean input) {
        this.executionYearEnroledMandatoryFlunked = input;
    }

    public Boolean getExecutionYearEnroledMandatoryInAdvance() {
        if (this.executionYearEnroledMandatoryInAdvance == null) {
            RegistrationHistoryReportService.addExecutionYearMandatoryCoursesData(this);
        }

        return this.executionYearEnroledMandatoryInAdvance;
    }

    protected void setExecutionYearEnroledMandatoryInAdvance(final boolean input) {
        this.executionYearEnroledMandatoryInAdvance = input;
    }

    public BigDecimal getExecutionYearCreditsMandatoryEnroled() {
        if (this.executionYearCreditsMandatoryEnroled == null) {
            RegistrationHistoryReportService.addExecutionYearMandatoryCoursesData(this);
        }

        return this.executionYearCreditsMandatoryEnroled;
    }

    protected void setExecutionYearCreditsMandatoryEnroled(final BigDecimal input) {
        this.executionYearCreditsMandatoryEnroled = input;
    }

    public BigDecimal getExecutionYearCreditsMandatoryApproved() {
        if (this.executionYearCreditsMandatoryApproved == null) {
            RegistrationHistoryReportService.addExecutionYearMandatoryCoursesData(this);
        }

        return this.executionYearCreditsMandatoryApproved;
    }

    protected void setExecutionYearCreditsMandatoryApproved(final BigDecimal input) {
        this.executionYearCreditsMandatoryApproved = input;
    }

    public LocalDate getExecutionYearConclusionDate() {
        if (this.executionYearConclusionDate == null) {
            // WARNING: is approved should be enough, but unfortunately there are some cases (like in FM) where an enrolment only has evaluations with improvements
            final Enrolment enrolment =
                    getEnrolments().stream().filter(i -> i.isApproved() && i.calculateConclusionDate() != null)
                            .max((x, y) -> x.calculateConclusionDate().compareTo(y.calculateConclusionDate())).orElse(null);

            final YearMonthDay date = enrolment == null ? null : enrolment.calculateConclusionDate();
            this.executionYearConclusionDate = date == null ? null : new LocalDate(date);
        }

        return this.executionYearConclusionDate;
    }

    public BigDecimal getCurrentAverage() {
        if (currentAverage == null) {
            currentAverage = RegistrationHistoryReportService.calculateCurrentAverage(this);
        }

        return currentAverage;
    }

    protected RegistrationRegimeType getRegimeType() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getRegimeType(getExecutionYear());
    }

    public String getRegimeTypeName() {
        final RegistrationRegimeType regimeType = getRegimeType();
        return regimeType == null ? null : regimeType.getLocalizedName();
    }

    public boolean isFirstTime() {
        final Registration registration = getRegistration();
        return registration == null ? false : registration.getRegistrationYear() == getExecutionYear();
    }

    public Integer getStudentNumber() {
        final Student student = getStudent();
        return student == null ? null : student.getNumber();
    }

    public Integer getRegistrationNumber() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getNumber();
    }

    public String getOtherRegistrationNumbers() {
        return getRegistration().getStudent().getRegistrationsSet().stream().map(r -> r.getNumber())
                .filter(n -> n.intValue() != getRegistration().getNumber().intValue()).distinct().sorted()
                .map(n -> String.valueOf(n)).collect(Collectors.joining(","));
    }

    public Integer getTotalNumberOfRegistrations() {
        return getRegistration().getStudent().getRegistrationsSet().size();
    }

    public String getDegreeCode() {
        final Degree degree = getDegree();
        return degree != null ? degree.getCode() : null;
    }

    public String getDegreeMinistryCode() {
        final Degree degree = getDegree();
        return degree != null ? degree.getMinistryCode() : null;
    }

    protected DegreeType getDegreeType() {
        final Degree degree = getDegree();
        return degree == null ? null : degree.getDegreeType();
    }

    public String getDegreeTypeName() {
        final DegreeType degreeType = getDegreeType();
        return degreeType == null ? null : degreeType.getName().getContent();
    }

    public String getDegreePresentationName() {
        final Degree degree = getDegree();
        return degree == null ? null : degree.getPresentationNameI18N().getContent();
    }

    public String getDegreeConclusionName() {
        final DegreeCurricularPlan curricularPlan = getStudentCurricularPlan().getDegreeCurricularPlan();
        return curricularPlan.getAllCoursesGroups().stream()
                .filter(cg -> cg.getProgramConclusion() != null && cg.getProgramConclusion().isTerminal())
                .filter(cg -> cg.getConclusionTitle() != null && !cg.getConclusionTitle().isEmpty()).findFirst()
                .map(cg -> cg.getConclusionTitle().getContent()).orElseGet(() -> getDegreePresentationName());
    }

    protected IngressionType getIngressionType() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getIngressionType();
    }

    public String getIngressionTypeDescription() {
        final IngressionType type = getIngressionType();
        return type == null ? null : type.getDescription().getContent();
    }

    protected RegistrationProtocol getRegistrationProtocol() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getRegistrationProtocol();
    }

    public String getRegistrationProtocolDescription() {
        final RegistrationProtocol protocol = getRegistrationProtocol();
        return protocol == null ? null : protocol.getDescription().getContent();
    }

    public LocalDate getStartDate() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getStartDate().toLocalDate();
    }

    public String getRegistrationYear() {
        final Registration registration = getRegistration();
        final ExecutionYear year = registration.getRegistrationYear();
        return year == null ? null : year.getQualifiedName();
    }

    public String getStudentCurricularPlanName() {
        final StudentCurricularPlan scp = getStudentCurricularPlan();
        return scp == null ? null : scp.getName();
    }

    public Integer getStudentCurricularPlanCount() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getStudentCurricularPlansSet().size();
    }

    public String getSchoolClasses() {
        return getRegistration().getSchoolClassesSet().stream()
                .filter(sc -> sc.getExecutionPeriod().getExecutionYear() == getExecutionYear())
                .sorted(Comparator.comparing(SchoolClass::getExecutionPeriod))
                .map(sc -> String.format("%s (S%d)", sc.getName(), sc.getExecutionPeriod().getChildOrder()))
                .collect(Collectors.joining("; "));
    }

    public String getLastEnrolmentExecutionYear() {
        final Registration registration = getRegistration();
        final ExecutionYear year = registration == null ? null : registration.getLastEnrolmentExecutionYear();
        return year == null ? null : year.getQualifiedName();
    }

    public String getLastActiveRegistrationDataExecutionYear() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.findActiveRegistrationExecutionYears()
                .max(ExecutionYear.COMPARATOR_BY_BEGIN_DATE).map(ExecutionYear::getQualifiedName).orElse(null);
    }

    public String getRegistrationObservations() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getRegistrationObservationsSet().stream()
                .map(o -> o.getUpdatedBy() + ":" + o.getValue()).collect(Collectors.joining(" \n --------------\n "));
    }

    private PrecedentDegreeInformation getCompletedPrecedentInformation() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getCompletedDegreeInformation();
    }

    private PrecedentDegreeInformation getPreviousPrecedentInformation() {
        final Registration registration = getRegistration();
        return registration == null ? null : registration.getPreviousDegreeInformation();
    }

    public String getQualificationInstitutionName() {
        final PrecedentDegreeInformation info = getCompletedPrecedentInformation();
        return info == null ? null : info.getInstitutionName();
    }

    public String getQualificationSchoolLevel() {
        return Optional.ofNullable(getCompletedPrecedentInformation()).map(PrecedentDegreeInformation::getEducationLevelType)
                .map(elt -> elt.getName().getContent()).orElse(null);
    }

    public String getQualificationDegreeDesignation() {
        final PrecedentDegreeInformation info = getCompletedPrecedentInformation();
        return info == null ? null : info.getDegreeDesignation();
    }

    public String getQualificationCountry() {
        return getCountryFrom(getCompletedPrecedentInformation());
    }

    public String getQualificationConclusionGrade() {
        return Optional.ofNullable(getCompletedPrecedentInformation()).map(PrecedentDegreeInformation::getConclusionGrade)
                .orElse(null);
    }

    public Integer getQualificationConclusionYear() {
        return Optional.ofNullable(getCompletedPrecedentInformation()).map(PrecedentDegreeInformation::getConclusionYear)
                .orElse(null);
    }

    public String getOriginInstitutionName() {
        final PrecedentDegreeInformation info = getPreviousPrecedentInformation();
        final Unit precedentInstitution = info.getInstitution();
        return precedentInstitution == null ? null : precedentInstitution.getName();
    }

    public String getOriginSchoolLevel() {
        return Optional.ofNullable(getPreviousPrecedentInformation()).map(PrecedentDegreeInformation::getEducationLevelType)
                .map(elt -> elt.getName().getContent()).orElse(null);
    }

    public String getOriginDegreeDesignation() {
        final PrecedentDegreeInformation info = getPreviousPrecedentInformation();
        return info == null ? null : info.getDegreeDesignation();
    }

    public String getOriginCountry() {
        return getCountryFrom(getPreviousPrecedentInformation());
    }

    public String getOriginConclusionGrade() {
        return Optional.ofNullable(getPreviousPrecedentInformation()).map(PrecedentDegreeInformation::getConclusionGrade)
                .orElse(null);
    }

    public Integer getOriginConclusionYear() {
        return Optional.ofNullable(getPreviousPrecedentInformation()).map(PrecedentDegreeInformation::getConclusionYear)
                .orElse(null);
    }

    private String getCountryFrom(PrecedentDegreeInformation info) {
        return Optional.ofNullable(info).map(i -> i.getCountry()).map(c -> c.getName()).orElse(null);
    }

    public String getUsername() {
        final Person person = getPerson();
        return person == null ? null : person.getUsername();
    }

    public String getPersonName() {
        final Person person = getPerson();
        return person == null ? null : person.getName();
    }

    public String getPersonGivenNames() {
        return Optional.ofNullable(getPerson()).map(Person::getProfile).map(UserProfile::getGivenNames).orElse("");
    }

    public String getPersonFamilyNames() {
        return Optional.ofNullable(getPerson()).map(Person::getProfile).map(UserProfile::getFamilyNames).orElse("");
    }

    public String getIdDocumentType() {
        return Optional.ofNullable(getPerson()).map(Person::getDefaultIdentificationDocument)
                .map(IdentificationDocument::getIdentificationDocumentType).map(type -> type.getName().getContent()).orElse(null);
    }

    public String getDocumentIdNumber() {
        return Optional.ofNullable(getPerson()).map(person -> person.getDefaultIdentificationDocument().getValue()).orElse(null);
    }

    public LocalDate getDocumentIdExpirationDate() {
        final Person person = getPerson();
        return person == null ? null : person.getDefaultIdentificationDocument().getExpirationDate();
    }

    public String getGender() {
        final Person person = getPerson();
        final Gender gender = person.getGender();
        return gender == null ? null : gender.getLocalizedName();
    }

    @Deprecated(forRemoval = true)
    public YearMonthDay getDateOfBirthYearMonthDay() {
        final Person person = getPerson();
        return person == null ? null : person.getDateOfBirthYearMonthDay();
    }

    public LocalDate getDateOfBirth() {
        return Optional.ofNullable(getPerson()).map(p -> p.getDateOfBirthYearMonthDay()).map(dt -> dt.toLocalDate()).orElse(null);
    }

    public String getNameOfFather() {
        final Person person = getPerson();
        return person == null ? null : person.getNameOfFather();
    }

    public String getNameOfMother() {
        final Person person = getPerson();
        return person == null ? null : person.getNameOfMother();
    }

    public String getNationality() {
        final Person person = getPerson();
        final Country country = person.getCountry();
        return country == null ? null : country.getLocalizedName().getContent();
    }

    public String getCountryOfBirth() {
        final Person person = getPerson();
        final Country country = person.getCountryOfBirth();
        return country == null ? null : country.getLocalizedName().getContent();
    }

    public String getFiscalNumber() {
        return PersonCustomer.uiPersonFiscalNumber(getPerson());
    }

    public String getDistrictOfBirth() {
        final Person person = getPerson();
        return person == null ? null : person.getDistrictOfBirth();
    }

    public String getDistrictSubdivisionOfBirth() {
        final Person person = getPerson();
        return person == null ? null : person.getDistrictSubdivisionOfBirth();
    }

    public String getParishOfBirth() {
        final Person person = getPerson();
        return person == null ? null : person.getParishOfBirth();
    }

    public String getDefaultEmailAddressValue() {
        final Person person = getPerson();
        return person == null ? null : person.getDefaultEmailAddressValue();
    }

    public String getInstitutionalEmailAddressValue() {
        final Person person = getPerson();
        return person == null ? null : person.getInstitutionalEmailAddressValue();
    }

    public String getOtherEmailAddresses() {
        final Person person = getPerson();
        return person == null ? null : person.getEmailAddresses().stream().map(e -> e.getValue())
                .collect(Collectors.joining(","));
    }

    public String getDefaultPhoneNumber() {
        final Person person = getPerson();
        return person == null ? null : person.getDefaultPhoneNumber();
    }

    public String getDefaultMobilePhoneNumber() {
        final Person person = getPerson();
        return person == null ? null : person.getDefaultMobilePhoneNumber();
    }

    public String getEmergencyContact() {
        final Person person = getPerson();
        return Optional.ofNullable(person).map(p -> p.getProfile()).map(up -> up.getEmergencyContact()).map(ec -> ec.getContact())
                .orElse(null);
    }

    public boolean hasDefaultPhysicalAddress() {
        final Person person = getPerson();
        return person == null ? false : person.hasDefaultPhysicalAddress();
    }

    private PhysicalAddress getDefaultPhysicalAddressObject() {
        final Person person = getPerson();
        return person == null ? null : person.getDefaultPhysicalAddress();
    }

    public String getDefaultPhysicalAddress() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getAddress();
    }

    public String getDefaultPhysicalAddressDistrictOfResidence() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getDistrictOfResidence();
    }

    public String getDefaultPhysicalAddressDistrictSubdivisionOfResidence() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getDistrictSubdivisionOfResidence();
    }

    public String getDefaultPhysicalAddressParishOfResidence() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getParishOfResidence();
    }

    public String getDefaultPhysicalAddressArea() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getArea();
    }

    public String getDefaultPhysicalAddressAreaCode() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getAreaCode();
    }

    public String getDefaultPhysicalAddressAreaOfAreaCode() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getAreaOfAreaCode();
    }

    public String getDefaultPhysicalAddressCountryOfResidenceName() {
        final PhysicalAddress address = getDefaultPhysicalAddressObject();
        return address == null ? null : address.getCountryOfResidenceName();
    }

    public boolean isTuitionCharged() {
        final AcademicTreasuryEvent event =
                TuitionServices.findAcademicTreasuryEventTuitionForRegistration(registration, getExecutionYear());

        return event != null && event.isCharged();
    }

    private AcademicTreasuryEvent getTreasuryEventOfTuitionForRegistration() {
        if (this.treasuryEvent != null) {
            return this.treasuryEvent;
        }

        this.treasuryEvent = TuitionServices.findAcademicTreasuryEventTuitionForRegistration(registration, getExecutionYear());

        return this.treasuryEvent;
    }

    public BigDecimal getTuitionAmount() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        return treasuryEvent == null ? BigDecimal.ZERO : treasuryEvent.getAmountWithVatToPay()
                .add(treasuryEvent.getNetExemptedAmount());
    }

    public BigDecimal getPaidTuitionAmount() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        return treasuryEvent == null ? BigDecimal.ZERO : treasuryEvent.getAmountWithVatToPay()
                .subtract(treasuryEvent.getRemainingAmountToPay());
    }

    public BigDecimal getNetExemptTuitionAmount() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        return treasuryEvent == null ? BigDecimal.ZERO : treasuryEvent.getNetExemptedAmount();
    }

    public BigDecimal getRemainingAmountToPay() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        return treasuryEvent == null ? BigDecimal.ZERO : treasuryEvent.getRemainingAmountToPay();
    }

    public BigDecimal getRemainingAmountToPayInDue() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        return treasuryEvent == null ? BigDecimal.ZERO : treasuryEvent.getRemainingAmountToPayInDue();
    }

    public Long getNumberOfTuitionInstallments() {
        final AcademicTreasuryEvent treasuryEvent = getTreasuryEventOfTuitionForRegistration();
        if (treasuryEvent == null) {
            return 0l;
        }

        return DebitEntry.findActive(treasuryEvent).map(de -> de.getProduct())
                .filter(p -> p != TreasurySettings.getInstance().getInterestProduct()).distinct().count();
    }

    public Integer getEnrolmentYears() {
        return getEnrolmentExecutionYears().size();
    }

    public Integer getEnrolmentYearsIncludingPrecedentRegistrations() {
        return getEnrolmentExecutionYearsIncludingPrecedentRegistrations().size();
    }

    public boolean isPrescriptionConfigured() {
        final PrescriptionConfig config = PrescriptionConfig.findBy(getDegreeCurricularPlan());
        return config != null && !config.getPrescriptionEntriesSet().isEmpty();
    }

    public BigDecimal getEnrolmentYearsForPrescription() {
        final PrescriptionConfig config = PrescriptionConfig.findBy(getDegreeCurricularPlan());
        if (config == null) {
            return null;
        }

        //TODO: move logic to PrescriptionConfig?

        final Collection<ExecutionYear> executionYears =
                config.filterExecutionYears(registration, getEnrolmentExecutionYearsIncludingPrecedentRegistrations());
        BigDecimal result = new BigDecimal(executionYears.size());
        BigDecimal bonification = BigDecimal.ZERO;
        for (final ExecutionYear iter : executionYears) {
            bonification = bonification.add(config.getBonification(StatuteServices.findStatuteTypes(getRegistration(), iter),
                    getRegistration().isPartialRegime(iter)));
        }

        return BigDecimal.ZERO.max(result.subtract(bonification));
    }

    public Boolean getCanPrescribe() {
        final PrescriptionConfig config = PrescriptionConfig.findBy(getDegreeCurricularPlan());
        if (config == null) {
            return null;
        }

        final BigDecimal studentEcts =
                RegistrationServices.getCurriculumAtEndOfYear(registration, executionYear).getSumEctsCredits();

        final int enrolmentYearsForPrescription = getEnrolmentYearsForPrescription().intValue();

        Comparator<? super PrescriptionEntry> comparator = (x, y) -> x.getEnrolmentYears().compareTo(y.getEnrolmentYears());

        final PrescriptionEntry biggestEntryValue =
                config.getPrescriptionEntriesSet().stream().sorted(comparator.reversed()).findFirst().orElse(null);

        if (biggestEntryValue != null && enrolmentYearsForPrescription > biggestEntryValue.getEnrolmentYears().intValue()) {
            return studentEcts.compareTo(biggestEntryValue.getMinEctsApproved()) < 0;
        }

        final PrescriptionEntry entry = config.getPrescriptionEntriesSet().stream()
                .filter(e -> enrolmentYearsForPrescription <= e.getEnrolmentYears().intValue()).sorted(comparator).findFirst()
                .orElse(null);

        if (entry == null) {
            throw new AcademicExtensionsDomainException("error.RegistrationHistoryReport.prescriptionConfig.is.missing");
        }

        return studentEcts.compareTo(entry.getMinEctsApproved()) < 0;

    }

    private Set<ExecutionYear> getEnrolmentExecutionYears() {
        return registration.findActiveRegistrationExecutionYears().filter(ey -> ey.isBeforeOrEquals(getExecutionYear()))
                .collect(Collectors.toSet());
    }

    private Set<ExecutionYear> getEnrolmentExecutionYearsIncludingPrecedentRegistrations() {
        return registration.findActiveRegistrationExecutionYearsIncludingPrecedentRegistrations()
                .filter(ey -> ey.isBeforeOrEquals(getExecutionYear())).collect(Collectors.toSet());
    }

    public String getOtherConcludedRegistrationYears() {
        final StringBuilder result = new StringBuilder();

        getStudent().getRegistrationsSet().stream()

                .filter(r -> r != registration && r.isConcluded() && r.getLastStudentCurricularPlan() != null)

                .forEach(r -> {

                    final SortedSet<ExecutionYear> executionYears =
                            Sets.newTreeSet(ExecutionYear.COMPARATOR_BY_BEGIN_DATE.reversed());
                    r.findActiveRegistrationExecutionYears().forEach(executionYears::add);

                    if (!executionYears.isEmpty()) {
                        result.append(executionYears.first().getQualifiedName()).append('|');
                    }

                });

        return result.toString().endsWith("|") ? result.delete(result.length() - 1, result.length())
                .toString() : result.toString();
    }

    public ResearchArea getResearchArea() {
        return getRegistration().getResearchArea();
    }

    public Degree getAffinityDegree() {
        final ExternalCurriculumGroup affinityCycle = getAffinityCycleCurriculumGroup();
        return affinityCycle != null ? affinityCycle.getDegreeModule().getDegree() : null;
    }

    public DegreeCurricularPlan getAffinityDegreeCurricularPlan() {
        final ExternalCurriculumGroup affinityCycle = getAffinityCycleCurriculumGroup();
        return affinityCycle != null ? affinityCycle.getDegreeModule().getParentDegreeCurricularPlan() : null;
    }

    private ExternalCurriculumGroup getAffinityCycleCurriculumGroup() {
        final StudentCurricularPlan studentCurricularPlan = getStudentCurricularPlan();
        return studentCurricularPlan.getExternalCurriculumGroups()
                .isEmpty() ? null : studentCurricularPlan.getExternalCurriculumGroups().iterator().next();
    }

    public String getIban() {
        return getPerson().getIban();
    }

    public String getHealthCardNumber() {
        return getPerson().getHealthCardNumber();
    }

    public Boolean getExecutionYearEnroledOptionalFlunked() {
        if (this.executionYearEnroledOptionalFlunked == null) {
            RegistrationHistoryReportService.addExecutionYearOptionalCoursesData(this);
        }

        return this.executionYearEnroledOptionalFlunked;
    }

    protected void setExecutionYearEnroledOptionalFlunked(final boolean input) {
        this.executionYearEnroledOptionalFlunked = input;
    }

    public Boolean getExecutionYearEnroledOptionalInAdvance() {
        if (this.executionYearEnroledOptionalInAdvance == null) {
            RegistrationHistoryReportService.addExecutionYearOptionalCoursesData(this);
        }

        return this.executionYearEnroledOptionalInAdvance;
    }

    protected void setExecutionYearEnroledOptionalInAdvance(final boolean input) {
        this.executionYearEnroledOptionalInAdvance = input;
    }

    public BigDecimal getExecutionYearCreditsOptionalEnroled() {
        if (this.executionYearCreditsOptionalEnroled == null) {
            RegistrationHistoryReportService.addExecutionYearOptionalCoursesData(this);
        }

        return this.executionYearCreditsOptionalEnroled;
    }

    protected void setExecutionYearCreditsOptionalEnroled(final BigDecimal input) {
        this.executionYearCreditsOptionalEnroled = input;
    }

    public BigDecimal getExecutionYearCreditsOptionalApproved() {
        if (this.executionYearCreditsOptionalApproved == null) {
            RegistrationHistoryReportService.addExecutionYearOptionalCoursesData(this);
        }

        return this.executionYearCreditsOptionalApproved;
    }

    protected void setExecutionYearCreditsOptionalApproved(final BigDecimal input) {
        this.executionYearCreditsOptionalApproved = input;
    }

    //Ticket
    public Integer getNumberApprovedCoursesForExecutionYear() {
        if (this.numberApprovedCoursesForExecutionYear == null) {
            RegistrationHistoryReportService.addApprovedCoursesForExecutionYearData(this);
        }

        return this.numberApprovedCoursesForExecutionYear;
    }

    protected void setNumberApprovedCoursesForExecutionYear(final Integer input) {
        this.numberApprovedCoursesForExecutionYear = input;
    }

    public BigDecimal getCreditsApprovedCoursesForExecutionYear() {
        if (this.creditsApprovedCoursesForExecutionYear == null) {
            RegistrationHistoryReportService.addApprovedCoursesForExecutionYearData(this);
        }

        return this.creditsApprovedCoursesForExecutionYear;
    }

    protected void setCreditsApprovedCoursesForExecutionYear(final BigDecimal input) {
        this.creditsApprovedCoursesForExecutionYear = input;
    }

    public Integer getNumberFlunkedCoursesForExecutionYear() {
        if (this.numberFlunkedCoursesForExecutionYear == null) {
            RegistrationHistoryReportService.addFlunkedCoursesForExecutionYearData(this);
        }

        return this.numberFlunkedCoursesForExecutionYear;
    }

    protected void setNumberFlunkedCoursesForExecutionYear(final Integer input) {
        this.numberFlunkedCoursesForExecutionYear = input;
    }

    public BigDecimal getCreditsFlunkedCoursesForExecutionYear() {
        if (this.creditsFlunkedCoursesForExecutionYear == null) {
            RegistrationHistoryReportService.addFlunkedCoursesForExecutionYearData(this);
        }

        return this.creditsFlunkedCoursesForExecutionYear;
    }

    protected void setCreditsFlunkedCoursesForExecutionYear(final BigDecimal input) {
        this.creditsFlunkedCoursesForExecutionYear = input;
    }

    public String getDegreeUnitAggregatePath() {
        Unit self = getRegistration().getDegree().getUnit();
        return self.getParentUnits().stream().map(u -> u.getParentUnitsPresentationName(" > ") + " > " + self.getName()).sorted()
                .collect(Collectors.joining("; "));
    }

    public Integer getMobilityInCount() {
        return (int) getRegistration().getMobilityRegistrationInformationsSet().stream().filter(m -> m.isIncoming()).count();
    }

    public Integer getMobilityOutCount() {
        return (int) getRegistration().getMobilityRegistrationInformationsSet().stream().filter(m -> !m.isIncoming()).count();
    }

    public String getPhotographState() {
        List<Photograph> photos = Optional.ofNullable(getPerson()).map(Person::getPhotographHistory).orElse(List.of());
        if (photos.stream().anyMatch(p -> p.getState() == PhotoState.APPROVED)) {
            return AcademicExtensionsUtil.bundle("label.RegistrationHistoryReport.Approved");
        } else if (photos.stream().anyMatch(p -> p.getState() == PhotoState.PENDING)) {
            return AcademicExtensionsUtil.bundle("label.RegistrationHistoryReport.Pending");
        }
        return AcademicExtensionsUtil.bundle("label.RegistrationHistoryReport.NoPhotograph");
    }

    //Allow multithread processing to load data in parallel
    public void preloadData() {
        getCurricularYear();
        isTuitionCharged(); //no internal cache
        getPaidTuitionAmount(); //no internal cache
        getTuitionAmount(); //no internal cache
        getHasImprovementEvaluations(); //no internal cache
        getHasPreviousReingressionIncludingPrecedentRegistrations(); //no internal cache
        getHasEnrolmentsWithoutShifts(); //no internal cache
        getLastEnrolmentUpdateDateTime(); //no internal cache
        getLastEnrolmentExecutionYear(); //no internal cache
        getLastActiveRegistrationDataExecutionYear(); //no internal cache
        getAverage(); //no internal cache
        getConclusionReports();
        getNumberOfTuitionInstallments(); //no internal cache
    }

}
