export type CustomerContact = {
  birthDate: string
  phone: string
  email: string
  telephone: string
  address: string
}

export type ApplicationApplicant = CustomerContact & { name: string }

export const defaultCustomerContact: CustomerContact = {
  birthDate: '',
  phone: '010-0000-1234',
  email: '',
  telephone: '',
  address: '',
}

export function readCustomerContact(data: { contact?: Partial<CustomerContact>; phone?: string } | null): CustomerContact {
  const { contact, phone } = data ?? {}
  const formerPhone = typeof phone === 'string' && phone ? phone : defaultCustomerContact.phone
  return {
    birthDate: typeof contact?.birthDate === 'string' ? contact.birthDate : '',
    phone: typeof contact?.phone === 'string' ? contact.phone : formerPhone,
    email: typeof contact?.email === 'string' ? contact.email : '',
    telephone: typeof contact?.telephone === 'string' ? contact.telephone : '',
    address: typeof contact?.address === 'string' ? contact.address : '',
  }
}

export const phoneDigits = (value: string) => value.replace(/[\s-]/g, '')

export function formatPhone(value: string) {
  if (!value) return ''
  const areaLength = value.startsWith('02') ? 2 : value.startsWith('050') ? 4 : 3
  return [value.slice(0, areaLength), value.slice(areaLength, -4), value.slice(-4)].join('-')
}

export function maskMobile(value: string) {
  return phoneDigits(value).replace(/^(\d{3})\d{3,4}(\d{4})$/, '$1-****-$2')
}

export const validContactEmail = (value: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)
