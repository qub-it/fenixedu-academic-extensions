package org.fenixedu.academic;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.fenixedu.academic.domain.Attends;
import org.fenixedu.academic.domain.DegreeInfo;
import org.fenixedu.academic.domain.Enrolment;
import org.fenixedu.academic.domain.EnrolmentEvaluation;
import org.fenixedu.academic.domain.EvaluationConfiguration;
import org.fenixedu.academic.domain.ExecutionCourse;
import org.fenixedu.academic.domain.Qualification;
import org.fenixedu.academic.domain.SchoolClass;
import org.fenixedu.academic.domain.curricularPeriod.CurricularPeriod;
import org.fenixedu.academic.domain.curricularRules.EnrolmentPeriodRestrictionsInitializer;
import org.fenixedu.academic.domain.curricularRules.StudentScheduleListeners;
import org.fenixedu.academic.domain.curricularRules.UnavailableForEnrolmentRule;
import org.fenixedu.academic.domain.curricularRules.executors.ruleExecutors.CurricularRuleConfigurationInitializer;
import org.fenixedu.academic.domain.degreeStructure.CompetenceCourseInformation;
import org.fenixedu.academic.domain.degreeStructure.DegreeModule;
import org.fenixedu.academic.domain.degreeStructure.OptionalCurricularCourse;
import org.fenixedu.academic.domain.enrolment.EnrolmentServices;
import org.fenixedu.academic.domain.evaluation.EnrolmentEvaluationExtendedInformation;
import org.fenixedu.academic.domain.evaluation.EvaluationComparator;
import org.fenixedu.academic.domain.evaluation.config.MarkSheetSettings;
import org.fenixedu.academic.domain.evaluation.season.EvaluationSeasonServices;
import org.fenixedu.academic.domain.exceptions.DomainException;
import org.fenixedu.academic.domain.organizationalStructure.Party;
import org.fenixedu.academic.domain.organizationalStructure.Unit;
import org.fenixedu.academic.domain.student.Registration;
import org.fenixedu.academic.domain.student.RegistrationDataByExecutionYear;
import org.fenixedu.academic.domain.student.RegistrationDataByExecutionYearExtendedInformation;
import org.fenixedu.academic.domain.student.RegistrationExtendedInformation;
import org.fenixedu.academic.domain.student.RegistrationObservations;
import org.fenixedu.academic.domain.student.RegistrationRegimeVerifierInitializer;
import org.fenixedu.academic.domain.student.RegistrationServices;
import org.fenixedu.academic.domain.student.curriculum.CurriculumConfigurationInitializer;
import org.fenixedu.academic.domain.student.curriculum.CurriculumLineExtendedInformation;
import org.fenixedu.academic.domain.student.curriculum.CurriculumLineServices;
import org.fenixedu.academic.domain.student.curriculum.EctsAndWeightProviders;
import org.fenixedu.academic.domain.student.curriculum.conclusion.ConclusionProcessListenersInitializer;
import org.fenixedu.academic.domain.studentCurriculum.Credits;
import org.fenixedu.academic.domain.studentCurriculum.CurriculumLine;
import org.fenixedu.academic.domain.studentCurriculum.Dismissal;
import org.fenixedu.academic.service.services.manager.MergeExecutionCourses;
import org.fenixedu.academicextensions.util.AcademicExtensionsUtil;
import org.fenixedu.bennu.core.domain.Bennu;
import org.fenixedu.bennu.core.i18n.BundleUtil;
import org.fenixedu.bennu.core.signals.Signal;
import org.fenixedu.bennu.core.util.CoreConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import pt.ist.fenixframework.Atomic;
import pt.ist.fenixframework.Atomic.TxMode;
import pt.ist.fenixframework.FenixFramework;
import pt.ist.fenixframework.dml.DeletionListener;
import pt.ist.fenixframework.dml.runtime.RelationAdapter;

@WebListener
public class FenixeduAcademicExtensionsInitializer implements ServletContextListener {

    private static final Logger logger = LoggerFactory.getLogger(FenixeduAcademicExtensionsInitializer.class);

    private static final int CURRICULAR_YEAR_MIGRATION_BATCH_SIZE = 1000;
    private volatile Thread curricularYearMigrationThread;

    @Override
    public void contextDestroyed(final ServletContextEvent event) {
        final Thread migrationThread = curricularYearMigrationThread;
        if (migrationThread != null) {
            migrationThread.interrupt();
        }
    }

    @Override
    public void contextInitialized(final ServletContextEvent event) {
        initialize(event);
        startCurricularYearMigration();
    }

    @Atomic(mode = TxMode.SPECULATIVE_READ)
    private void initialize(final ServletContextEvent event) {

        CurriculumLineServices.initialize();
        RegistrationServices.initialize();
        EnrolmentServices.initialize();

        CurricularRuleConfigurationInitializer.init();
        ConclusionProcessListenersInitializer.init();
        CurriculumConfigurationInitializer.init();
        RegistrationRegimeVerifierInitializer.init();

        RegistrationExtendedInformation.setupDeleteListener();
        RegistrationDataByExecutionYearExtendedInformation.setupDeleteListener();
        EctsAndWeightProviders.init();

        setupListenersForStudentSchedule();

        CurriculumLineExtendedInformation.setupDeleteListener();

        RegistrationObservations.setupDeleteListener();

        EnrolmentEvaluationExtendedInformation.setupDeleteListener();

        MarkSheetSettings.init();

        EnrolmentPeriodRestrictionsInitializer.init();

        EvaluationSeasonServices.initialize();
        EvaluationSeasonServices.setEnrolmentsInEvaluationsDependOnAcademicalActsBlocked(FenixEduAcademicExtensionsConfiguration
                .getConfiguration().getEnrolmentsInEvaluationsDependOnAcademicalActsBlocked());

        EvaluationConfiguration.setEnrolmentEvaluationOrder(new EvaluationComparator());

        setupListenerForCurricularPeriodDelete();
        setupListenerForEnrolmentDelete();
        setupListenerForSchoolClassDelete();
        setupListenerForInvalidEquivalences();

        registerDeletionListenerOnEnrolmentEvaluation();
        registerDeletionListenerOnCurriculumLineForCourseGradingTable();
        registerDeletionListenerOnDegreeModuleForCurriculumLineLogs();

        registerDeletionListenerOnQualification();

        registerDeletionListenerOnUnit();

        registerDeletionListenersForDynamicFields();

        UnavailableForEnrolmentRule.initializeDomainListenersAndExtensions();

        MergeExecutionCourses.registerMergeHandler(FenixeduAcademicExtensionsInitializer::mergeExecutionCoursesMarksheets);
    }

    private synchronized void startCurricularYearMigration() {
        if (curricularYearMigrationThread != null && curricularYearMigrationThread.isAlive()) {
            logger.info("Curricular year migration is already running.");
            return;
        }

        curricularYearMigrationThread =
                new Thread(this::migrateCurricularYearToRegistrationDataByExecutionYear, "curricular-year-migration");
        curricularYearMigrationThread.setDaemon(true);
        curricularYearMigrationThread.start();
    }

    private void setupListenersForStudentSchedule() {
        Signal.register(Enrolment.SIGNAL_CREATED, StudentScheduleListeners.SHIFTS_ENROLLER);
    }

    private void setupListenerForCurricularPeriodDelete() {
        FenixFramework.getDomainModel().registerDeletionListener(CurricularPeriod.class,
                (final CurricularPeriod curricularPeriod) -> {
                    if (curricularPeriod.getConfiguration() != null) {
                        curricularPeriod.getConfiguration().delete();
                    }
                });
    }

    private void setupListenerForEnrolmentDelete() {
        Attends.getRelationAttendsEnrolment().addListener(new RelationAdapter<Enrolment, Attends>() {
            @Override
            public void beforeRemove(final Enrolment enrolment, final Attends attends) {
                final Registration registration = attends.getRegistration();
                if (registration != null) {
                    registration.getShiftsFor(attends.getExecutionCourse()).forEach(s -> s.unenrol(registration));
                }
            }
        });
    }

    private void setupListenerForSchoolClassDelete() {
        FenixFramework.getDomainModel().registerDeletionListener(SchoolClass.class, new DeletionListener<SchoolClass>() {

            @Override
            public void deleting(final SchoolClass schoolClass) {
                schoolClass.getRegistrationsSet().clear();
                schoolClass.setNextSchoolClass(null);
                schoolClass.getPreviousSchoolClassesSet().clear();
            }
        });
    }

    private void setupListenerForInvalidEquivalences() {
        Dismissal.getRelationCreditsDismissalEquivalence().addListener(new RelationAdapter<Dismissal, Credits>() {
            @Override
            public void beforeAdd(final Dismissal dismissal, final Credits credits) {
                if (credits != null && dismissal != null && (dismissal.isCreditsDismissal() || dismissal.isOptional())
                        && credits.isEquivalence() && FenixEduAcademicExtensionsConfiguration.getConfiguration()
                                .getRestrictEquivalencesToCurricularCourses()) {
                    throw new DomainException("error.Equivalence.can.only.be.applied.to.curricular.courses");

                }
            }
        });
    }

    private void registerDeletionListenerOnEnrolmentEvaluation() {
        FenixFramework.getDomainModel().registerDeletionListener(EnrolmentEvaluation.class, enrolmentEvaluation -> {
            if (enrolmentEvaluation.getCompetenceCourseMarkSheet() != null) {
                throw new RuntimeException(BundleUtil.getString(AcademicExtensionsUtil.BUNDLE,
                        "error.unenrolment.not.possible.student.already.in.marksheet"));
            }
        });
    }

    private void registerDeletionListenerOnCurriculumLineForCourseGradingTable() {
        FenixFramework.getDomainModel().registerDeletionListener(CurriculumLine.class, new DeletionListener<CurriculumLine>() {

            @Override
            public void deleting(final CurriculumLine line) {
                if (line.getCourseGradingTable() != null) {
                    line.getCourseGradingTable().delete();
                }
            }
        });
    }

    private void registerDeletionListenerOnDegreeModuleForCurriculumLineLogs() {
        FenixFramework.getDomainModel().registerDeletionListener(DegreeModule.class, dm -> {

            dm.getCurriculumLineLogsSet().forEach(log -> log.delete());

            if (dm instanceof OptionalCurricularCourse) {
                final OptionalCurricularCourse optionalCurricularCourse = (OptionalCurricularCourse) dm;
                optionalCurricularCourse.getOptionalEnrolmentLogsSet().forEach(log -> log.delete());
            }
        });

    }

    private void registerDeletionListenerOnQualification() {
        FenixFramework.getDomainModel().registerDeletionListener(Qualification.class, q -> {
            q.getAcademicAreasSet().clear();
            q.getQualificationTypesSet().clear();
            q.setDegreeUnit(null);
            q.setInstitutionUnit(null);
            q.setLevel(null);
        });
    }

    private void registerDeletionListenerOnUnit() {
        FenixFramework.getDomainModel().registerDeletionListener(Unit.class, u -> {
            u.getAcademicAreasSet().clear();
            u.setMarkSheetSettings(null);
        });
    }

    private void registerDeletionListenersForDynamicFields() {

        FenixFramework.getDomainModel().registerDeletionListener(CompetenceCourseInformation.class,
                cci -> cci.getDynamicFieldSet().forEach(df -> {
                    df.setCompetenceCourseInformation(null);
                    df.delete();
                }));

        FenixFramework.getDomainModel().registerDeletionListener(DegreeInfo.class, di -> di.getDynamicFieldSet().forEach(df -> {
            df.setDegreeInfo(null);
            df.delete();
        }));

        FenixFramework.getDomainModel().registerDeletionListener(Party.class, p -> p.getDynamicFieldSet().forEach(df -> {
            df.setParty(null);
            df.delete();
        }));

    }

    private static void mergeExecutionCoursesMarksheets(final ExecutionCourse from, final ExecutionCourse to) {
        to.getCompetenceCourseMarkSheetSet().addAll(from.getCompetenceCourseMarkSheetSet());
        from.getCompetenceCourseMarkSheetSet().clear();
    }

    private void migrateCurricularYearToRegistrationDataByExecutionYear() {
        final long migrationStartedAt = System.nanoTime();
        logger.info("---------------------------------------");
        logger.info(
                "Migrating RegistrationDataByExecutionYearExtendedInformation 'curricularYear' field to RegistrationDataByExecutionYear");

        try {
            final List<String> entryExternalIds = getRegistrationDataByExecutionYearExtendedInformationExternalIds();
            final int totalEntries = entryExternalIds.size();
            int processedEntries = 0;
            int migratedEntries = 0;
            int alreadyMigratedEntries = 0;
            int nullEntries = 0;
            int deletedEntries = 0;

            for (int start = 0; start < totalEntries; start += CURRICULAR_YEAR_MIGRATION_BATCH_SIZE) {
                if (Thread.currentThread().isInterrupted()) {
                    logger.warn("Curricular-year migration interrupted after processing {}/{} records in {}.", processedEntries,
                            totalEntries, formatElapsedTime(migrationStartedAt));
                    return;
                }

                final int end = Math.min(start + CURRICULAR_YEAR_MIGRATION_BATCH_SIZE, totalEntries);
                final int[] batchResult = migrateCurricularYearBatch(entryExternalIds.subList(start, end));

                processedEntries += end - start;
                migratedEntries += batchResult[0];
                alreadyMigratedEntries += batchResult[1];
                nullEntries += batchResult[2];
                deletedEntries += batchResult[3];

                logger.info("Curricular-year migration progress: {}/{} records processed ({} migrated, {} already populated, "
                                + "{} without a legacy value, {} deleted during migration); {} elapsed since start.", processedEntries,
                        totalEntries, migratedEntries, alreadyMigratedEntries, nullEntries, deletedEntries,
                        formatElapsedTime(migrationStartedAt));
            }

            logger.info("Migrated curricular year for {}/{} RegistrationDataByExecutionYear instances.", migratedEntries,
                    totalEntries);
            logger.info("Validation: {} migrated + {} already migrated + {} without curricular year + {} deleted = {} total",
                    migratedEntries, alreadyMigratedEntries, nullEntries, deletedEntries, totalEntries);
            logger.info("Curricular-year migration completed in {}.", formatElapsedTime(migrationStartedAt));
            logger.info("---------------------------------------");
        } catch (final RuntimeException e) {
            logger.error("Curricular-year migration failed after {}. Remaining records will be retried on a later startup.",
                    formatElapsedTime(migrationStartedAt), e);
        }
    }

    private static String formatElapsedTime(final long startedAt) {
        final long elapsedSeconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startedAt);
        return String.format("%d:%02d", elapsedSeconds / 60, elapsedSeconds % 60);
    }

    @Atomic(mode = TxMode.SPECULATIVE_READ)
    private List<String> getRegistrationDataByExecutionYearExtendedInformationExternalIds() {
        final Set<RegistrationDataByExecutionYearExtendedInformation> entries =
                Bennu.getInstance().getRegistrationDataByExecutionYearExtendedInformationsSet();
        final List<String> externalIds = new ArrayList<>(entries.size());
        for (final RegistrationDataByExecutionYearExtendedInformation entry : entries) {
            externalIds.add(entry.getExternalId());
        }
        return externalIds;
    }

    @Atomic(mode = TxMode.WRITE)
    private int[] migrateCurricularYearBatch(final List<String> entryExternalIds) {
        int migratedEntries = 0;
        int alreadyMigratedEntries = 0;
        int nullEntries = 0;
        int deletedEntries = 0;

        for (final String externalId : entryExternalIds) {
            final RegistrationDataByExecutionYearExtendedInformation info = FenixFramework.getDomainObject(externalId);
            if (info == null) {
                deletedEntries++;
                continue;
            }

            final RegistrationDataByExecutionYear data = info.getDataByExecutionYear();
            final Integer stored = info.getStoredCurricularYearForMigration();
            if (stored == null) {
                nullEntries++;
            } else if (data.getCurricularYear() == null) {
                data.setCurricularYear(stored);
                migratedEntries++;
            } else {
                alreadyMigratedEntries++;
            }
        }

        return new int[] { migratedEntries, alreadyMigratedEntries, nullEntries, deletedEntries };
    }

    @SuppressWarnings("unchecked")
    static public <T> T loadClass(final String key, final String value) {
        T result = null;

        try {

            if (StringUtils.isNotBlank(value)) {
                result = (T) Class.forName(value).newInstance();
            } else {

                final String message = "Property [" + key + "] must be defined in configuration file";
                if (CoreConfiguration.getConfiguration().developmentMode()) {
                    logger.error("{}. Empty value may lead to wrong system behaviour", message);
                } else {
                    throw new RuntimeException(message);
                }
            }

        } catch (ClassNotFoundException | InstantiationException | IllegalAccessException e) {
            throw new RuntimeException("An error occured loading class: " + value, e);
        }

        if (result != null) {
            logger.debug("Using " + result.getClass().getSimpleName());
        }

        return result;
    }
}
