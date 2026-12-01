import { render } from '@testing-library/react';
import { useForm } from 'react-hook-form';
import { PasswordField } from '@/src/features/auth/components/password-field';

type HarnessValues = { password: string };

type HarnessProps = Partial<Parameters<typeof PasswordField<HarnessValues>>[0]>;

const Harness = (props: HarnessProps) => {
  const { register } = useForm<HarnessValues>();
  return <PasswordField<HarnessValues> register={register} fieldName="password" {...props} />;
};

/** Renders PasswordField inside a real react-hook-form context, as the pages do. */
export const renderPasswordField = (props: HarnessProps = {}) => render(<Harness {...props} />);
