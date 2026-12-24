import { useId } from 'react'
import { todayIsoDate } from '../format'
import type { FieldErrors, PassengerFormValues } from '../validation'

type Props = {
  index: number
  values: PassengerFormValues
  errors: FieldErrors
  onChange: (field: keyof PassengerFormValues, value: string) => void
  onRemove?: () => void // left out for the only passenger: a booking needs at least one
}

/** The inputs for one passenger. Errors are looked up by the backend-style key, e.g. "passengers[0].lastName". */
export function PassengerFields({ index, values, errors, onChange, onRemove }: Props) {
  const key = `passengers[${index}]`
  return (
    <fieldset className="passenger">
      <legend>
        Passenger {index + 1}
        {onRemove && (
          <button type="button" className="link-button remove-passenger" onClick={onRemove}>
            Remove
          </button>
        )}
      </legend>

      <div className="passenger-fields">
        <TextField
          label="First name"
          value={values.firstName}
          error={errors[`${key}.firstName`]}
          onChange={(value) => onChange('firstName', value)}
          autoComplete="given-name"
        />
        <TextField
          label="Last name"
          value={values.lastName}
          error={errors[`${key}.lastName`]}
          onChange={(value) => onChange('lastName', value)}
          autoComplete="family-name"
        />
        <TextField
          label="Date of birth"
          type="date"
          max={todayIsoDate()}
          value={values.dateOfBirth}
          error={errors[`${key}.dateOfBirth`]}
          onChange={(value) => onChange('dateOfBirth', value)}
          autoComplete="bday"
        />
      </div>
    </fieldset>
  )
}

type TextFieldProps = {
  label: string
  value: string
  error?: string
  onChange: (value: string) => void
  type?: string
  max?: string
  autoComplete?: string
}

/**
 * A labelled input with its error message underneath.
 * The error sits OUTSIDE the <label> (otherwise a screen reader would read it as
 * part of the field's name) and is linked to the input with aria-describedby.
 */
export function TextField({ label, value, error, onChange, type = 'text', max, autoComplete }: TextFieldProps) {
  const inputId = useId()
  const errorId = useId()
  return (
    <div className="field">
      <label htmlFor={inputId}>{label}</label>
      <input
        id={inputId}
        type={type}
        value={value}
        max={max}
        autoComplete={autoComplete}
        onChange={(e) => onChange(e.target.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
      />
      {error && (
        <span className="field-error" id={errorId}>
          {error}
        </span>
      )}
    </div>
  )
}
