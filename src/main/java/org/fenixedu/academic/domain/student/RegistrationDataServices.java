package org.fenixedu.academic.domain.student;

import org.fenixedu.academic.domain.ExecutionYear;
import org.fenixedu.academic.domain.exceptions.DomainException;

@Deprecated(forRemoval = true)
public class RegistrationDataServices {

    static public void delete(final RegistrationDataByExecutionYear input) {
        if (input.getRegistration().hasAnyEnrolmentsIn(input.getExecutionYear())) {
            throw new DomainException("error.RegistrationDataByExecutionYear.checkDeletion.hasAnyEnrolments",
                    input.getExecutionYear().getQualifiedName());
        }

        input.delete();
    }

    static public void setCurricularYear(final RegistrationDataByExecutionYear data, final Integer update) {
        RegistrationServices.setCurricularYear(data, update);
    }

    static public Integer getOverridenCurricularYear(Registration registration, ExecutionYear executionYear) {
        final RegistrationDataByExecutionYear data =
                executionYear == null ? null : getRegistrationData(registration, executionYear);

        return data == null ? null : data.getCurricularYear();
    }

    static public RegistrationDataByExecutionYear getRegistrationData(final Registration registration, final ExecutionYear year) {

        for (final RegistrationDataByExecutionYear iter : registration.getRegistrationDataByExecutionYearSet()) {
            if (iter.getExecutionYear() == year) {
                return iter;
            }
        }

        return null;
    }

    static public RegistrationDataByExecutionYear getFirstRegistrationData(final Registration registration) {
        return registration == null ? null : registration.getRegistrationDataByExecutionYearSet().stream()
                .min((i, j) -> i.getExecutionYear().compareTo(j.getExecutionYear())).orElse(null);
    }

    static public RegistrationDataByExecutionYear getLastRegistrationData(final Registration registration) {
        return registration == null ? null : registration.getRegistrationDataByExecutionYearSet().stream()
                .max((i, j) -> i.getExecutionYear().compareTo(j.getExecutionYear())).orElse(null);
    }

}
