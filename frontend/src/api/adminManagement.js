import api from "./client";


const BASE_URL = "/admin/management";

const MANAGED_TYPES = [

    "restaurants",

    "riders",

    "food",
];


function validateType(type) {

    if (!MANAGED_TYPES.includes(type)) {

        throw new Error(
            "Invalid management type."
        );
    }

    return type;
}


// ==========================================
// GET MANAGEMENT RECORDS
// ==========================================

export async function getManagedItems(
    type,
    signal
) {

    const resource =
        validateType(type);


    const response = await api.get(

        `${BASE_URL}/${resource}`,

        {
            signal,
        }
    );


    if (!Array.isArray(response.data)) {

        throw new Error(
            "Invalid management response."
        );
    }

    return response.data;
}


// ==========================================
// GET SAVED IMAGES
// ==========================================

export async function getManagedImages(
    type,
    signal
) {

    const resource =
        validateType(type);


    const response = await api.get(

        `${BASE_URL}/images/${resource}`,

        {
            signal,
        }
    );


    if (!Array.isArray(response.data)) {

        throw new Error(
            "Invalid image response."
        );
    }


    return Object.fromEntries(

        response.data.map(item => [

            item.id,

            item.image_url || null,
        ])
    );
}


// ==========================================
// CREATE MANAGEMENT ITEM
// ==========================================

export async function createManagedItem(
    type,
    payload
) {

    const resource =
        validateType(type);


    if (
        resource === "restaurants"

        || resource === "riders"
    ) {

        const {

            image = null,

            ...details

        } = payload;


        const response = await api.post(

            `${BASE_URL}/${resource}/with-image`,

            {

                details,

                image,
            }
        );

        return response.data;
    }


    const response = await api.post(

        `${BASE_URL}/food`,

        payload
    );


    return response.data;
}


// ==========================================
// UPDATE IMAGE
// ==========================================

export async function updateManagedImage(
    type,
    id,
    image
) {

    const resource =
        validateType(type);


    await api.patch(

        `${BASE_URL}/images/${resource}/${encodeURIComponent(id)}`,

        {
            image: image || null,
        }
    );
}


// ==========================================
// REMOVE MANAGEMENT ITEM
// ==========================================

export async function removeManagedItem(
    type,
    id
) {

    const resource =
        validateType(type);


    await api.delete(

        `${BASE_URL}/${resource}/${encodeURIComponent(id)}`
    );
}


// ==========================================
// RESTORE MANAGEMENT ITEM
// ==========================================

export async function restoreManagedItem(
    type,
    id
) {

    const resource =
        validateType(type);


    await api.post(

        `${BASE_URL}/${resource}/${encodeURIComponent(id)}/restore`
    );
}